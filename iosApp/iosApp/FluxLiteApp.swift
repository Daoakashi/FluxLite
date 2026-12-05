import SwiftUI
import UIKit
import UserNotifications
import FluxLiteKit

/// FluxLite pour iPhone et iPad : l'interface et la logique sont en Kotlin (FluxLiteKit, partagé avec Android),
/// cette appli Swift fournit les briques du système (voir NatifIos).
@main
struct FluxLiteApp: App {
    @UIApplicationDelegateAdaptor(DelegueAppli.self) private var delegue
    @Environment(\.scenePhase) private var phase

    var body: some Scene {
        WindowGroup {
            VueCompose()
                .ignoresSafeArea(.all)
                .preferredColorScheme(.dark)
                .onOpenURL { url in FluxLiteIos.shared.lienOuvert(url: url.absoluteString) }
        }
        .onChange(of: phase) { nouvelle in
            if nouvelle == .active { FluxLiteIos.shared.auPremierPlan() }
        }
    }
}

/// L'interface Compose Multiplatform dans SwiftUI.
struct VueCompose: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        FluxLiteIosKt.creerFluxLite(natif: NatifIos.shared)
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}
}

/// Notifications : affichées aussi quand FluxLite est ouvert ; toucher une alerte ouvre la caméra.
final class DelegueAppli: NSObject, UIApplicationDelegate, UNUserNotificationCenterDelegate {
    static let actionCouper = "COUPER_SON"
    static let categorieAlarme = "ALARME"

    func application(_ application: UIApplication,
                     didFinishLaunchingWithOptions options: [UIApplication.LaunchOptionsKey: Any]? = nil) -> Bool {
        let centre = UNUserNotificationCenter.current()
        centre.delegate = self
        let couper = UNNotificationAction(identifier: DelegueAppli.actionCouper, title: "Couper le son du téléphone",
                                          options: [])
        centre.setNotificationCategories([
            UNNotificationCategory(identifier: DelegueAppli.categorieAlarme, actions: [couper], intentIdentifiers: [],
                                   options: [])
        ])
        return true
    }

    func userNotificationCenter(_ center: UNUserNotificationCenter, willPresent notification: UNNotification,
                                withCompletionHandler fini: @escaping (UNNotificationPresentationOptions) -> Void) {
        if #available(iOS 14.0, *) { fini([.banner, .list, .sound]) } else { fini([.alert, .sound]) }
    }

    func userNotificationCenter(_ center: UNUserNotificationCenter, didReceive reponse: UNNotificationResponse,
                                withCompletionHandler fini: @escaping () -> Void) {
        let id = reponse.notification.request.identifier
        if reponse.actionIdentifier == DelegueAppli.actionCouper {
            FluxLiteIos.shared.couperSon()
        } else if id.hasPrefix("camera|") {
            FluxLiteIos.shared.cameraDemandee(id: String(id.dropFirst("camera|".count)))
        }
        fini()
    }
}
