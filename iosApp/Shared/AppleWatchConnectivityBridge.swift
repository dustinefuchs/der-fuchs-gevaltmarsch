import Foundation
import WatchConnectivity
import RuckCore

/// Real-time telemetry heartbeat streamed from Apple Watch -> iPhone over `WatchConnectivity`.
/// Strictly HR-gated: `heartRateBpm` is 0 and `isHeartRateSynced` is false unless genuine
/// optical Watch HR (> 40 bpm) is actively arriving.
struct WatchLiveTelemetryPacket: Equatable {
    let heartRateBpm: Int32
    let isHeartRateSynced: Bool
    let isWatchTracking: Bool
    let isWatchPaused: Bool
    let elapsedSeconds: Int64
    let distanceMeters: Double
    let timestampEpochMillis: Int64

    /// True if this packet carries a real, fresh heart-rate reading within `maxAgeMillis`.
    func hasFreshRealHeartRate(nowEpochMillis: Int64, maxAgeMillis: Int64 = 15_000) -> Bool {
        guard isHeartRateSynced && heartRateBpm > 40 else { return false }
        let age = nowEpochMillis - timestampEpochMillis
        return age >= -5_000 && age <= maxAgeMillis
    }
}

/// Pure, unit-testable dictionary codec shared by iPhone and Apple Watch for `WatchConnectivity`
/// messages, application contexts, and GZIP-compressed `RuckCore.Workout` payloads.
enum WatchConnectivityCodec {
    static let keyMessageType = "dfg_msg_type"
    static let typeLiveTelemetry = "live_telemetry"
    static let typeProfileState = "profile_state"
    static let typeWorkoutGzip = "workout_gzip"
    static let typeWorkoutAck = "workout_ack"
    static let typeRequestSync = "request_sync"

    static let keyProfileJson = ProfileStoreRepository.companion.KEY_PROFILES_JSON
    static let keyProfileUpdatedAtMs = "profile_updated_at_ms"

    static let keyHrBpm = "hr_bpm"
    static let keyHrSynced = "hr_synced"
    static let keyWatchTracking = "watch_tracking"
    static let keyWatchPaused = "watch_paused"
    static let keyElapsedSec = "elapsed_sec"
    static let keyDistanceM = "distance_m"
    static let keyTimestampMs = "ts_ms"

    static let keyWorkoutId = WorkoutSyncProtocol.shared.DATA_KEY_WORKOUT_ID
    static let keyWorkoutGzipData = WorkoutSyncProtocol.shared.DATA_KEY_WORKOUT_ASSET
    static let keySyncTimestampMs = WorkoutSyncProtocol.shared.DATA_KEY_SYNC_TIMESTAMP
    static let keyAckTimestampMs = WorkoutSyncProtocol.shared.DATA_KEY_ACK_TIMESTAMP

    /// Threshold above which GZIP workout transfers use `transferFile` instead of `transferUserInfo`
    /// to stay comfortably below WatchConnectivity's 65 KB userInfo dictionary limit.
    static let maxInlineGzipBytes = 55_000

    static func encodeLiveTelemetry(_ packet: WatchLiveTelemetryPacket) -> [String: Any] {
        [
            keyMessageType: typeLiveTelemetry,
            keyHrBpm: Int(packet.heartRateBpm),
            keyHrSynced: packet.isHeartRateSynced,
            keyWatchTracking: packet.isWatchTracking,
            keyWatchPaused: packet.isWatchPaused,
            keyElapsedSec: Int(packet.elapsedSeconds),
            keyDistanceM: packet.distanceMeters,
            keyTimestampMs: packet.timestampEpochMillis
        ]
    }

    static func decodeLiveTelemetry(_ dict: [String: Any]) -> WatchLiveTelemetryPacket? {
        guard (dict[keyMessageType] as? String) == typeLiveTelemetry else { return nil }
        let hr = (dict[keyHrBpm] as? NSNumber)?.int32Value ?? 0
        let hrSynced = (dict[keyHrSynced] as? Bool) ?? false
        let tracking = (dict[keyWatchTracking] as? Bool) ?? false
        let paused = (dict[keyWatchPaused] as? Bool) ?? false
        let elapsed = (dict[keyElapsedSec] as? NSNumber)?.int64Value ?? 0
        let dist = (dict[keyDistanceM] as? NSNumber)?.doubleValue ?? 0.0
        let ts = (dict[keyTimestampMs] as? NSNumber)?.int64Value ?? PlatformSupportKt.currentTimeMillis()
        return WatchLiveTelemetryPacket(
            heartRateBpm: hrSynced && hr > 40 ? hr : 0,
            isHeartRateSynced: hrSynced && hr > 40,
            isWatchTracking: tracking,
            isWatchPaused: paused,
            elapsedSeconds: elapsed,
            distanceMeters: dist,
            timestampEpochMillis: ts
        )
    }

    static func encodeProfileContext(json: String, updatedAtEpochMillis: Int64) -> [String: Any] {
        [
            keyMessageType: typeProfileState,
            keyProfileJson: json,
            keyProfileUpdatedAtMs: updatedAtEpochMillis
        ]
    }

    static func decodeProfileJson(from dict: [String: Any]) -> String? {
        guard let json = dict[keyProfileJson] as? String, !json.isEmpty else { return nil }
        return json
    }

    static func encodeWorkoutUserInfo(workout: Workout, nowEpochMillis: Int64) -> (dictionary: [String: Any], gzipData: Data) {
        let kotlinBytes = WorkoutSyncProtocol.shared.encodeWorkoutGzip(workout: workout)
        let gzipData = Data(kotlinByteArray: kotlinBytes)
        let dict: [String: Any] = [
            keyMessageType: typeWorkoutGzip,
            keyWorkoutId: workout.id,
            keyWorkoutGzipData: gzipData,
            keySyncTimestampMs: nowEpochMillis
        ]
        return (dict, gzipData)
    }

    static func decodeWorkoutFromUserInfo(_ dict: [String: Any]) -> Workout? {
        guard (dict[keyMessageType] as? String) == typeWorkoutGzip,
              let gzipData = dict[keyWorkoutGzipData] as? Data,
              !gzipData.isEmpty else {
            return nil
        }
        return decodeWorkoutGzipData(gzipData)
    }

    static func decodeWorkoutGzipData(_ gzipData: Data) -> Workout? {
        guard !gzipData.isEmpty else { return nil }
        let kotlinBytes = gzipData.toKotlinByteArray()
        return WorkoutSyncProtocol.shared.decodeWorkoutGzip(compressedBytes: kotlinBytes)
    }

    static func encodeWorkoutAck(workoutId: String, nowEpochMillis: Int64) -> [String: Any] {
        [
            keyMessageType: typeWorkoutAck,
            keyWorkoutId: workoutId,
            keyAckTimestampMs: nowEpochMillis
        ]
    }

    static func decodeWorkoutAckId(from dict: [String: Any]) -> String? {
        guard (dict[keyMessageType] as? String) == typeWorkoutAck,
              let id = dict[keyWorkoutId] as? String,
              !id.isEmpty else {
            return nil
        }
        return id
    }

    static func encodeSyncRequest(nowEpochMillis: Int64) -> [String: Any] {
        [
            keyMessageType: typeRequestSync,
            keyTimestampMs: nowEpochMillis
        ]
    }

    static func isSyncRequest(_ dict: [String: Any]) -> Bool {
        (dict[keyMessageType] as? String) == typeRequestSync
    }
}

/// Cross-target Apple `WatchConnectivity` session bridge shared between iPhone (`DerFuchsGewaltmarsch`)
/// and Apple Watch (`DerFuchsWatch`).
///
/// Supports:
/// - Bidirectional `ProfileStoreState` JSON sync via `updateApplicationContext` + instant `sendMessage`
/// - Real-time Watch -> iPhone Heart Rate & workout telemetry heartbeats via `sendMessage`
/// - Guaranteed background Watch -> iPhone completed workout transfers (`transferUserInfo` or `transferFile`
///   for large GZIP workouts) with delivery acknowledgements (`WORKOUT_ACK`).
final class AppleWatchConnectivityBridge: NSObject, ObservableObject {

    @Published private(set) var isSupported: Bool = WCSession.isSupported()
    @Published private(set) var isActivated: Bool = false
    @Published private(set) var isReachable: Bool = false
    @Published private(set) var isPaired: Bool = false
    @Published private(set) var isCounterpartAppInstalled: Bool = false
    @Published private(set) var isCompanionPairedAndInstalled: Bool = false
    @Published private(set) var lastSyncEventSummary: String? = nil
    @Published private(set) var lastPeerContactEpochMillis: Int64 = 0

    var onProfileStateJsonReceived: ((String) -> Void)?
    var onLiveTelemetryReceived: ((WatchLiveTelemetryPacket) -> Void)?
    var onWorkoutReceived: ((Workout) -> Void)?
    var onWorkoutAckReceived: ((String) -> Void)?
    var onSyncRequested: (() -> Void)?
    var onSessionActivated: (() -> Void)?
    var onReachabilityBecameAvailable: (() -> Void)?

    private var session: WCSession? {
        WCSession.isSupported() ? WCSession.default : nil
    }

    func activate() {
        guard let session else { return }
        session.delegate = self
        if session.activationState == .activated {
            refreshSessionFlags(session)
        } else {
            session.activate()
        }
    }

    func refreshStatus() {
        guard let session, session.activationState == .activated else { return }
        refreshSessionFlags(session)
    }

    private func refreshSessionFlags(_ session: WCSession) {
        let activated = session.activationState == .activated
        guard activated else {
            DispatchQueue.main.async { [weak self] in
                guard let self else { return }
                self.isActivated = false
                self.isReachable = false
                self.isPaired = false
                self.isCounterpartAppInstalled = false
                self.isCompanionPairedAndInstalled = false
            }
            return
        }

        let reachable = session.isReachable
        #if os(iOS)
        let paired = session.isPaired
        let counterpartInstalled = session.isWatchAppInstalled
        let pairedAndInstalled = paired && counterpartInstalled
        #elseif os(watchOS)
        let paired = true
        let counterpartInstalled = session.isCompanionAppInstalled
        let pairedAndInstalled = counterpartInstalled
        #else
        let paired = false
        let counterpartInstalled = false
        let pairedAndInstalled = false
        #endif

        DispatchQueue.main.async { [weak self] in
            guard let self else { return }
            let becameReachable = !self.isReachable && reachable
            self.isActivated = true
            self.isReachable = reachable
            self.isPaired = paired
            self.isCounterpartAppInstalled = counterpartInstalled
            self.isCompanionPairedAndInstalled = pairedAndInstalled
            if becameReachable {
                self.onReachabilityBecameAvailable?()
            }
        }
    }

    // MARK: - Outbound Sync Operations

    /// Syncs the full KMP `ProfileStoreState` JSON to the paired device via `updateApplicationContext`
    /// (persisted across launches) and also sends immediately via `sendMessage` if reachable.
    func pushProfileStateJson(_ json: String, updatedAtEpochMillis: Int64) {
        guard let session, session.activationState == .activated else { return }
        #if os(iOS)
        guard session.isPaired && session.isWatchAppInstalled else { return }
        #elseif os(watchOS)
        guard session.isCompanionAppInstalled else { return }
        #endif
        let payload = WatchConnectivityCodec.encodeProfileContext(
            json: json,
            updatedAtEpochMillis: updatedAtEpochMillis
        )
        try? session.updateApplicationContext(payload)
        if session.isReachable {
            session.sendMessage(payload, replyHandler: nil, errorHandler: nil)
        }
    }

    /// Streams a lightweight live telemetry / real HR heartbeat from Apple Watch to iPhone.
    func sendLiveTelemetry(_ packet: WatchLiveTelemetryPacket) {
        guard let session, session.activationState == .activated, session.isReachable else { return }
        #if os(watchOS)
        guard session.isCompanionAppInstalled else { return }
        #endif
        let payload = WatchConnectivityCodec.encodeLiveTelemetry(packet)
        session.sendMessage(payload, replyHandler: nil, errorHandler: nil)
    }

    /// Transfers a completed `RuckCore.Workout` GZIP-compressed to the paired iPhone.
    ///
    /// When the paired iPhone is actively reachable and the GZIP payload fits inline (`<= 55 KB`),
    /// delivers immediately via `sendMessage` (with automatic `transferUserInfo` fallback on error)
    /// so completed Watch rucks appear in iPhone History within a second — including in Xcode's
    /// Simulator where `transferUserInfo` frequently stalls. Large multi-hour workouts (`> 55 KB`)
    /// use `transferFile`.
    @discardableResult
    func transferWorkout(_ workout: Workout) -> Bool {
        guard let session, session.activationState == .activated else { return false }
        #if os(watchOS)
        guard session.isCompanionAppInstalled else { return false }
        #endif
        let nowMs = PlatformSupportKt.currentTimeMillis()
        let encoded = WatchConnectivityCodec.encodeWorkoutUserInfo(workout: workout, nowEpochMillis: nowMs)

        if encoded.gzipData.count <= WatchConnectivityCodec.maxInlineGzipBytes {
            if session.isReachable {
                session.sendMessage(
                    encoded.dictionary,
                    replyHandler: { [weak self] _ in
                        DispatchQueue.main.async {
                            self?.lastSyncEventSummary = "Sent ruck (\(encoded.gzipData.count) B) to iPhone"
                        }
                    },
                    errorHandler: { [weak self] _ in
                        self?.enqueueWorkoutUserInfoIfNeeded(
                            encoded.dictionary,
                            workoutId: workout.id,
                            byteCount: encoded.gzipData.count,
                            session: session
                        )
                    }
                )
            } else {
                enqueueWorkoutUserInfoIfNeeded(
                    encoded.dictionary,
                    workoutId: workout.id,
                    byteCount: encoded.gzipData.count,
                    session: session
                )
            }
            return true
        } else {
            // Large multi-hour workout: transfer via file queue so it never hits userInfo size limits
            let alreadyQueued = session.outstandingFileTransfers.contains {
                ($0.file.metadata?[WatchConnectivityCodec.keyWorkoutId] as? String) == workout.id
            }
            if alreadyQueued {
                return true
            }
            let tempUrl = FileManager.default.temporaryDirectory
                .appendingPathComponent("dfg_sync_\(workout.id).ruck.gz")
            do {
                try encoded.gzipData.write(to: tempUrl, options: .atomic)
                session.transferFile(
                    tempUrl,
                    metadata: [
                        WatchConnectivityCodec.keyMessageType: WatchConnectivityCodec.typeWorkoutGzip,
                        WatchConnectivityCodec.keyWorkoutId: workout.id,
                        WatchConnectivityCodec.keySyncTimestampMs: nowMs
                    ]
                )
                DispatchQueue.main.async { [weak self] in
                    self?.lastSyncEventSummary = "Queued large ruck file (\(encoded.gzipData.count / 1024) KB) for iPhone"
                }
                return true
            } catch {
                return false
            }
        }
    }

    private func enqueueWorkoutUserInfoIfNeeded(
        _ dictionary: [String: Any],
        workoutId: String,
        byteCount: Int,
        session: WCSession
    ) {
        let alreadyQueued = session.outstandingUserInfoTransfers.contains {
            ($0.userInfo[WatchConnectivityCodec.keyWorkoutId] as? String) == workoutId
        }
        if !alreadyQueued {
            session.transferUserInfo(dictionary)
        }
        DispatchQueue.main.async { [weak self] in
            self?.lastSyncEventSummary = "Queued ruck (\(byteCount) B) for iPhone"
        }
    }

    /// Cancels any lingering background `transferUserInfo` or `transferFile` entries for a workout
    /// once the paired iPhone has acknowledged saving it.
    func cancelPendingWorkoutTransfer(workoutId: String) {
        guard let session, session.activationState == .activated else { return }
        for transfer in session.outstandingUserInfoTransfers {
            if (transfer.userInfo[WatchConnectivityCodec.keyWorkoutId] as? String) == workoutId {
                transfer.cancel()
            }
        }
        for transfer in session.outstandingFileTransfers {
            if (transfer.file.metadata?[WatchConnectivityCodec.keyWorkoutId] as? String) == workoutId {
                transfer.cancel()
            }
        }
    }

    /// Sends a lightweight workout receipt acknowledgement back to the Watch.
    func sendWorkoutAck(workoutId: String) {
        guard let session, session.activationState == .activated else { return }
        #if os(iOS)
        guard session.isPaired && session.isWatchAppInstalled else { return }
        #endif
        let payload = WatchConnectivityCodec.encodeWorkoutAck(
            workoutId: workoutId,
            nowEpochMillis: PlatformSupportKt.currentTimeMillis()
        )
        if session.isReachable {
            session.sendMessage(payload, replyHandler: { _ in }) { _ in
                session.transferUserInfo(payload)
            }
        } else {
            session.transferUserInfo(payload)
        }
    }

    /// Requests the paired Watch to push any un-acknowledged workouts and refresh settings.
    func requestPeerSync() {
        guard let session, session.activationState == .activated else { return }
        refreshSessionFlags(session)
        #if os(iOS)
        guard session.isPaired && session.isWatchAppInstalled else { return }
        #elseif os(watchOS)
        guard session.isCompanionAppInstalled else { return }
        #endif
        let payload = WatchConnectivityCodec.encodeSyncRequest(
            nowEpochMillis: PlatformSupportKt.currentTimeMillis()
        )
        if session.isReachable {
            session.sendMessage(payload, replyHandler: { _ in }) { _ in
                session.transferUserInfo(payload)
            }
        } else {
            session.transferUserInfo(payload)
        }
    }

    // MARK: - Inbound Dispatch

    private func handleIncomingDictionary(_ dict: [String: Any]) {
        let nowMs = PlatformSupportKt.currentTimeMillis()
        DispatchQueue.main.async { [weak self] in
            self?.lastPeerContactEpochMillis = nowMs
        }

        if let profileJson = WatchConnectivityCodec.decodeProfileJson(from: dict) {
            DispatchQueue.main.async { [weak self] in
                self?.lastSyncEventSummary = "Synced profile & settings"
                self?.onProfileStateJsonReceived?(profileJson)
            }
            return
        }

        if let telemetry = WatchConnectivityCodec.decodeLiveTelemetry(dict) {
            DispatchQueue.main.async { [weak self] in
                self?.onLiveTelemetryReceived?(telemetry)
            }
            return
        }

        if let workout = WatchConnectivityCodec.decodeWorkoutFromUserInfo(dict) {
            DispatchQueue.main.async { [weak self] in
                self?.lastSyncEventSummary = "Received Watch ruck"
                self?.onWorkoutReceived?(workout)
            }
            return
        }

        if let ackId = WatchConnectivityCodec.decodeWorkoutAckId(from: dict) {
            DispatchQueue.main.async { [weak self] in
                self?.lastSyncEventSummary = "iPhone confirmed ruck sync"
                self?.onWorkoutAckReceived?(ackId)
            }
            return
        }

        if WatchConnectivityCodec.isSyncRequest(dict) {
            DispatchQueue.main.async { [weak self] in
                self?.onSyncRequested?()
            }
        }
    }
}

// MARK: - WCSessionDelegate

extension AppleWatchConnectivityBridge: WCSessionDelegate {
    func session(
        _ session: WCSession,
        activationDidCompleteWith activationState: WCSessionActivationState,
        error: Error?
    ) {
        refreshSessionFlags(session)
        guard activationState == .activated else { return }
        // Immediately apply any pending applicationContext that arrived while the app was closed
        let existingContext = session.receivedApplicationContext
        if !existingContext.isEmpty {
            handleIncomingDictionary(existingContext)
        }
        DispatchQueue.main.async { [weak self] in
            self?.onSessionActivated?()
        }
    }

    func sessionReachabilityDidChange(_ session: WCSession) {
        refreshSessionFlags(session)
    }

    #if os(iOS)
    func sessionDidBecomeInactive(_ session: WCSession) {
        refreshSessionFlags(session)
    }

    func sessionDidDeactivate(_ session: WCSession) {
        // Reactivate cleanly if the user switches between paired Apple Watches
        session.activate()
    }

    func sessionWatchStateDidChange(_ session: WCSession) {
        refreshSessionFlags(session)
    }
    #endif

    #if os(watchOS)
    func sessionCompanionStateDidChange(_ session: WCSession) {
        refreshSessionFlags(session)
    }
    #endif

    func session(_ session: WCSession, didReceiveApplicationContext applicationContext: [String: Any]) {
        refreshSessionFlags(session)
        handleIncomingDictionary(applicationContext)
    }

    func session(_ session: WCSession, didReceiveMessage message: [String: Any]) {
        refreshSessionFlags(session)
        handleIncomingDictionary(message)
    }

    func session(
        _ session: WCSession,
        didReceiveMessage message: [String: Any],
        replyHandler: @escaping ([String: Any]) -> Void
    ) {
        refreshSessionFlags(session)
        handleIncomingDictionary(message)
        replyHandler(["received": true])
    }

    func session(_ session: WCSession, didReceiveUserInfo userInfo: [String: Any] = [:]) {
        refreshSessionFlags(session)
        handleIncomingDictionary(userInfo)
    }

    func session(_ session: WCSession, didFinish userInfoTransfer: WCSessionUserInfoTransfer, error: Error?) {
        guard let error else { return }
        DispatchQueue.main.async { [weak self] in
            self?.lastSyncEventSummary = "Sync queued: \(error.localizedDescription)"
        }
    }

    func session(_ session: WCSession, didFinish fileTransfer: WCSessionFileTransfer, error: Error?) {
        guard let error else { return }
        DispatchQueue.main.async { [weak self] in
            self?.lastSyncEventSummary = "File sync error: \(error.localizedDescription)"
        }
    }

    func session(_ session: WCSession, didReceive file: WCSessionFile) {
        refreshSessionFlags(session)
        // Read file synchronously before WatchConnectivity cleans up the inbox URL upon return
        guard let data = try? Data(contentsOf: file.fileURL),
              let workout = WatchConnectivityCodec.decodeWorkoutGzipData(data) else {
            return
        }
        let nowMs = PlatformSupportKt.currentTimeMillis()
        DispatchQueue.main.async { [weak self] in
            self?.lastPeerContactEpochMillis = nowMs
            self?.lastSyncEventSummary = "Received Watch ruck file"
            self?.onWorkoutReceived?(workout)
        }
    }
}
