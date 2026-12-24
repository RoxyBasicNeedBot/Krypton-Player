import FirebaseCore
import FirebaseCrashlytics
import SwiftUI

@main
struct KryptonPlayerApp: App {
    @StateObject private var store = KryptonStore()

    init() {
        if Bundle.main.path(forResource: "GoogleService-Info", ofType: "plist") != nil {
            FirebaseApp.configure()
            Crashlytics.crashlytics().setCrashlyticsCollectionEnabled(true)
        }
    }

    var body: some Scene {
        WindowGroup {
            RootView()
                .environmentObject(store)
        }
    }
}
