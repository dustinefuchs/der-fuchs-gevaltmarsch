import Foundation
import RuckCore

/// Durable on-device workout repository shared by iPhone and Apple Watch.
///
/// Persists each [Workout] atomically using `RuckCore`'s canonical `WorkoutSyncProtocol`
/// JSON schema so saved sessions, `extraMetrics`, and `samples` survive app restarts
/// and remain 100% compatible with Android Room backups and WatchConnectivity sync payloads.
final class LocalWorkoutStore {

    private let directoryURL: URL
    private let fileManager: FileManager

    init(directoryName: String = "DerFuchsWorkouts", baseDirectory: URL? = nil, fileManager: FileManager = .default) {
        self.fileManager = fileManager
        let root: URL
        if let baseDirectory {
            root = baseDirectory
        } else if let appSupport = fileManager.urls(for: .applicationSupportDirectory, in: .userDomainMask).first {
            root = appSupport
        } else {
            root = fileManager.temporaryDirectory
        }
        self.directoryURL = root.appendingPathComponent(directoryName, isDirectory: true)
        ensureDirectoryExists()
    }

    private func ensureDirectoryExists() {
        if !fileManager.fileExists(atPath: directoryURL.path) {
            try? fileManager.createDirectory(at: directoryURL, withIntermediateDirectories: true)
        }
    }

    private func fileURL(for workoutId: String) -> URL {
        let sanitized = workoutId.replacingOccurrences(of: "/", with: "_")
            .replacingOccurrences(of: ":", with: "_")
        return directoryURL.appendingPathComponent("\(sanitized).ruck.json")
    }

    /// Loads all persisted workouts sorted newest-first by `startTimeEpochMillis`.
    func loadAll() -> [Workout] {
        ensureDirectoryExists()
        guard let urls = try? fileManager.contentsOfDirectory(
            at: directoryURL,
            includingPropertiesForKeys: nil,
            options: [.skipsHiddenFiles]
        ) else {
            return []
        }

        var loaded: [Workout] = []
        for url in urls where url.pathExtension == "json" {
            guard let json = try? String(contentsOf: url, encoding: .utf8), !json.isEmpty else {
                continue
            }
            let workout = WorkoutSyncProtocol.shared.decodeWorkoutJson(json: json)
            loaded.append(workout)
        }

        return loaded.sorted { $0.startTimeEpochMillis > $1.startTimeEpochMillis }
    }

    /// Saves or updates a single workout atomically on disk.
    @discardableResult
    func save(_ workout: Workout) -> Bool {
        ensureDirectoryExists()
        let json = WorkoutSyncProtocol.shared.encodeWorkoutJson(workout: workout)
        guard let data = json.data(using: .utf8) else { return false }
        let target = fileURL(for: workout.id)
        do {
            try data.write(to: target, options: .atomic)
            return true
        } catch {
            return false
        }
    }

    func saveAll(_ workouts: [Workout]) {
        for workout in workouts {
            _ = save(workout)
        }
    }

    func delete(id: String) {
        let target = fileURL(for: id)
        try? fileManager.removeItem(at: target)
    }

    func deleteAll() {
        guard let urls = try? fileManager.contentsOfDirectory(
            at: directoryURL,
            includingPropertiesForKeys: nil,
            options: [.skipsHiddenFiles]
        ) else { return }
        for url in urls where url.pathExtension == "json" {
            try? fileManager.removeItem(at: url)
        }
    }
}

// MARK: - Swift Data <-> KMP KotlinByteArray helpers (for GZIP sync & backups)

extension Data {
    init(kotlinByteArray: KotlinByteArray) {
        let count = Int(kotlinByteArray.size)
        var bytes = [UInt8](repeating: 0, count: count)
        for i in 0..<count {
            bytes[i] = UInt8(bitPattern: kotlinByteArray.get(index: Int32(i)))
        }
        self.init(bytes)
    }

    func toKotlinByteArray() -> KotlinByteArray {
        let array = KotlinByteArray(size: Int32(count))
        for (idx, byte) in enumerated() {
            array.set(index: Int32(idx), value: Int8(bitPattern: byte))
        }
        return array
    }
}
