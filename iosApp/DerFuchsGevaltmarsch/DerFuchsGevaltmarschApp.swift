import SwiftUI
import RuckCore

@main
struct DerFuchsGevaltmarschApp: App {
    @StateObject private var store = RuckAppStore()

    var body: some Scene {
        WindowGroup {
            RootTabView()
                .environmentObject(store)
                .preferredColorScheme(RuckPalette.preferredColorScheme(for: store.profileState.nightMode))
        }
    }
}

private struct RootTabView: View {
    @EnvironmentObject private var store: RuckAppStore
    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.scenePhase) private var scenePhase

    var body: some View {
        let palette = RuckPalette.forNightMode(store.profileState.nightMode, colorScheme: colorScheme)

        Group {
            if !store.profileState.hasAcceptedCurrentLegalAgreement {
                LegalAgreementGateView(palette: palette) {
                    store.acceptLegalAgreement()
                }
            } else {
                TabView {
                    RuckHomeView(palette: palette)
                        .tabItem {
                            Label("Ruck", systemImage: "figure.hiking")
                        }

                    HistoryView(palette: palette)
                        .tabItem {
                            Label("History", systemImage: "clock.arrow.circlepath")
                        }

                    ProfileSettingsView(palette: palette)
                        .tabItem {
                            Label("Profile", systemImage: "person.crop.circle")
                        }
                }
            }
        }
        .tint(palette.accent)
        .onAppear {
            store.onSceneActive()
        }
        .onChange(of: scenePhase) { _, newPhase in
            if newPhase == .active {
                store.onSceneActive()
            }
        }
    }
}
