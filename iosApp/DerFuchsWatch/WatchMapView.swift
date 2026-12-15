import SwiftUI
import MapKit
import CoreLocation
import RuckCore

/// Apple Watch Tactical Map page with Fox marker (Green = Locked, Red = Unlocked),
/// double-tap camera lock toggle, Satellite/Topo switch, and bright-green North badge (#00E676).
struct WatchMapView: View {
    @EnvironmentObject private var store: WatchRuckStore

    @State private var isCameraLocked: Bool = true
    @State private var cameraPosition: MapCameraPosition = .automatic
    @State private var cameraDistanceMeters: Double = 420.0
    @State private var mapHeadingDegrees: Double = 0.0

    private let northGreen = Color(red: 0.0, green: 0.902, blue: 0.463)
    private let unlockedRed = Color(red: 1.0, green: 0.231, blue: 0.188)

    private var mapStyle: MapStyle {
        store.mapType == .satellite
            ? .imagery(elevation: .flat)
            : .standard(elevation: .flat, emphasis: .automatic, pointsOfInterest: .excludingAll)
    }

    var body: some View {
        let haloColor = isCameraLocked ? northGreen : unlockedRed
        let trailColor = store.isRedNightVision ? Color(red: 0.95, green: 0.20, blue: 0.18) : Color.orange

        ZStack {
            Map(
                position: $cameraPosition,
                interactionModes: isCameraLocked ? [.zoom] : [.all]
            ) {
                if store.routeCoordinates.count >= 2 {
                    MapPolyline(coordinates: store.routeCoordinates)
                        .stroke(trailColor, style: StrokeStyle(lineWidth: 4, lineCap: .round, lineJoin: .round))
                }

                Annotation("", coordinate: store.currentCoordinate, anchor: .center) {
                    ZStack {
                        Circle()
                            .fill(haloColor.opacity(0.28))
                            .frame(width: 30, height: 30)
                        Circle()
                            .stroke(haloColor, lineWidth: 2)
                            .frame(width: 24, height: 24)
                        Image("FoxMarker")
                            .resizable()
                            .scaledToFill()
                            .frame(width: 20, height: 20)
                            .clipShape(Circle())
                    }
                }
            }
            .mapStyle(mapStyle)
            .mapControls {}
            .onMapCameraChange(frequency: .continuous) { ctx in
                mapHeadingDegrees = ctx.camera.heading
                cameraDistanceMeters = ctx.camera.distance
            }
            .simultaneousGesture(
                TapGesture(count: 2)
                    .onEnded {
                        isCameraLocked.toggle()
                        if isCameraLocked {
                            snapToFox()
                        }
                    }
            )
            .overlay(
                store.isRedNightVision
                    ? Color(red: 0.35, green: 0.0, blue: 0.0).opacity(0.32).allowsHitTesting(false)
                    : Color.clear.allowsHitTesting(false)
            )
            .ignoresSafeArea()

            // Top overlay: bright-green North badge (left) + Satellite/Topo pill (right)
            VStack {
                HStack {
                    ZStack {
                        Circle()
                            .fill(Color.black.opacity(0.75))
                            .overlay(Circle().stroke(northGreen.opacity(0.8), lineWidth: 1.2))
                            .frame(width: 26, height: 26)
                        VStack(spacing: -2) {
                            Image(systemName: "arrowtriangle.up.fill")
                                .font(.system(size: 6, weight: .bold))
                                .foregroundStyle(northGreen)
                            Text("N")
                                .font(.system(size: 9, weight: .black, design: .rounded))
                                .foregroundStyle(northGreen)
                        }
                        .rotationEffect(.degrees(-mapHeadingDegrees))
                    }

                    Spacer()

                    Button {
                        store.toggleMapType()
                    } label: {
                        Text(store.mapType == .satellite ? "SAT" : "TOPO")
                            .font(.system(size: 9, weight: .bold))
                            .padding(.horizontal, 7)
                            .padding(.vertical, 4)
                            .background(Color.black.opacity(0.75))
                            .foregroundStyle(.white)
                            .cornerRadius(7)
                    }
                    .buttonStyle(.plain)
                }
                .padding(.horizontal, 8)
                .padding(.top, 2)

                Spacer()

                // Compact bottom status pill showing lock hint
                Text(isCameraLocked ? "2× tap unlock" : "2× tap lock")
                    .font(.system(size: 9, weight: .bold))
                    .padding(.horizontal, 8)
                    .padding(.vertical, 3)
                    .background(Color.black.opacity(0.78))
                    .overlay(Capsule().stroke(haloColor.opacity(0.8), lineWidth: 1))
                    .foregroundStyle(haloColor)
                    .clipShape(Capsule())
                    .padding(.bottom, 4)
            }
        }
        .onAppear {
            snapToFox()
        }
        .onChange(of: store.currentCoordinate.latitude) { _, _ in
            if isCameraLocked { snapToFox() }
        }
        .onChange(of: store.headingDegrees) { _, _ in
            if isCameraLocked { snapToFox() }
        }
    }

    private func snapToFox() {
        let cam = MapCamera(
            centerCoordinate: store.currentCoordinate,
            distance: max(120.0, cameraDistanceMeters),
            heading: store.headingDegrees,
            pitch: 0
        )
        withAnimation(.easeInOut(duration: 0.3)) {
            cameraPosition = .camera(cam)
        }
    }
}
