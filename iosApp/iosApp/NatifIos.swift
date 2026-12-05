import Foundation
import UIKit
import AVFoundation
import UserNotifications
import FluxLiteKit

/// Briques du système iOS pour le code Kotlin partagé (protocole `Natif` de FluxLiteKit).
/// Le choix du chemin (réseau local / relais) et la vérification de la clé du PC Flux sont faits en Kotlin.
final class NatifIos: NSObject, Natif {
    static let shared = NatifIos()

    // MARK: appareil

    var version: String {
        Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "?"
    }

    var appareil: String {
        let d = UIDevice.current
        return "\(d.model) · \(d.systemName) \(d.systemVersion)"
    }

    var dossierDonnees: String {
        let fm = FileManager.default
        let dossier = (try? fm.url(for: .applicationSupportDirectory, in: .userDomainMask, appropriateFor: nil, create: true))
            ?? fm.temporaryDirectory
        let d = dossier.appendingPathComponent("FluxLite", isDirectory: true)
        try? fm.createDirectory(at: d, withIntermediateDirectories: true)
        return d.path
    }

    // MARK: réseau

    func sonder(hote: String, port: Int32, delaiMs: Int32, fini: @escaping (KotlinBoolean) -> Void) {
        Reseau.sonder(hote: hote, port: Int(port), delaiMs: Int(delaiMs)) { ok in fini(KotlinBoolean(bool: ok)) }
    }

    func ouvrirPont(relais: String, cle: String, fini: @escaping (KotlinInt, String?) -> Void) {
        PontRelais.ouvrir(relais: relais, cle: cle) { port, erreur in fini(KotlinInt(int: Int32(port)), erreur) }
    }

    func requete(url: String, methode: String, entetes: [String: String], corps: Data?, delaiSecondes: Double,
                 verifier: @escaping (Data) -> KotlinBoolean,
                 fini: @escaping (KotlinInt, Data?, String?, KotlinBoolean) -> Void) -> Annulable {
        Reseau.shared.requete(url: url, methode: methode, entetes: entetes, corps: corps, delai: delaiSecondes,
                              verifier: { verifier($0).boolValue }) { code, donnees, erreur, cle in
            fini(KotlinInt(int: Int32(code)), donnees, erreur, KotlinBoolean(bool: cle))
        }
    }

    func flux(url: String, entetes: [String: String], verifier: @escaping (Data) -> KotlinBoolean,
              donnees: @escaping (Data) -> Void, fin: @escaping (KotlinInt, String?, KotlinBoolean) -> Void) -> Annulable {
        Reseau.shared.flux(url: url, entetes: entetes, verifier: { verifier($0).boolValue }, donnees: donnees) { code, erreur, cle in
            fin(KotlinInt(int: Int32(code)), erreur, KotlinBoolean(bool: cle))
        }
    }

    func lireUrl(url: String, fini: @escaping (String?) -> Void) {
        guard let u = URL(string: url) else { fini(nil); return }
        var r = URLRequest(url: u, cachePolicy: .reloadIgnoringLocalCacheData, timeoutInterval: 10)
        r.setValue("FluxLite-iOS", forHTTPHeaderField: "User-Agent")
        URLSession.shared.dataTask(with: r) { d, rep, _ in
            guard let d = d, (rep as? HTTPURLResponse)?.statusCode == 200 else { fini(nil); return }
            fini(String(data: d, encoding: .utf8))
        }.resume()
    }

    // MARK: services

    private func surLeFilPrincipal(_ bloc: @escaping () -> Void) {
        if Thread.isMainThread { bloc() } else { DispatchQueue.main.async(execute: bloc) }
    }

    func ouvrirLien(url: String) {
        surLeFilPrincipal {
            let cible = url == "app-settings:" ? UIApplication.openSettingsURLString : url
            if let u = URL(string: cible) { UIApplication.shared.open(u) }
        }
    }

    func envoyerMail(adresse: String, sujet: String, corps: String) {
        var c = URLComponents()
        c.scheme = "mailto"
        c.path = adresse
        c.queryItems = [URLQueryItem(name: "subject", value: sujet), URLQueryItem(name: "body", value: corps)]
        if let u = c.url { surLeFilPrincipal { UIApplication.shared.open(u) } }
    }

    func partager(titre: String, texte: String) {
        surLeFilPrincipal {
            guard let haut = Ecrans.controleurDuHaut() else { return }
            // Fichier temporaire : « Enregistrer dans Fichiers », AirDrop, mail…
            let fichier = FileManager.default.temporaryDirectory.appendingPathComponent(titre)
            let element: Any = (try? texte.write(to: fichier, atomically: true, encoding: .utf8)) != nil ? fichier : texte
            let vue = UIActivityViewController(activityItems: [element], applicationActivities: nil)
            vue.popoverPresentationController?.sourceView = haut.view
            vue.popoverPresentationController?.sourceRect = CGRect(x: haut.view.bounds.midX, y: haut.view.bounds.midY,
                                                                   width: 1, height: 1)
            haut.present(vue, animated: true)
        }
    }

    func scannerQr(fini: @escaping (String?) -> Void, echec: @escaping () -> Void) {
        surLeFilPrincipal {
            LecteurQr.ouvrir(fini: fini, echec: echec)
        }
    }

    // MARK: coffre (trousseau)

    func chiffrer(texte: String) -> String { Coffre.chiffrer(texte) }

    func dechiffrer(donnees: String) -> String? { Coffre.dechiffrer(donnees) }

    // MARK: sons de l'alarme

    func chargerSons() { Sons.shared.charger() }
    func bip(entree: Bool) { Sons.shared.bip(entree: entree) }
    func sirene(marche: Bool) { Sons.shared.sirene(marche: marche) }

    var sonsActifs: Bool {
        get { UserDefaults.standard.object(forKey: "alarme.sons") as? Bool ?? true }
        set { UserDefaults.standard.set(newValue, forKey: "alarme.sons") }
    }

    // MARK: notifications

    func demanderNotifications(fini: @escaping (KotlinBoolean) -> Void) {
        UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound, .badge]) { ok, _ in
            DispatchQueue.main.async { fini(KotlinBoolean(bool: ok)) }
        }
    }

    func notifier(id: String, titre: String, texte: String, image: Data?, sonore: Bool, critique: Bool) {
        let c = UNMutableNotificationContent()
        c.title = titre
        c.body = texte
        if sonore { c.sound = .default }
        if critique {
            c.categoryIdentifier = DelegueAppli.categorieAlarme
            if #available(iOS 15.0, *) { c.interruptionLevel = .timeSensitive }
        }
        if let image = image {
            let f = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString + ".jpg")
            if (try? image.write(to: f)) != nil,
               let piece = try? UNNotificationAttachment(identifier: "photo", url: f, options: nil) {
                c.attachments = [piece]
            }
        }
        let centre = UNUserNotificationCenter.current()
        centre.removeDeliveredNotifications(withIdentifiers: [id])
        centre.add(UNNotificationRequest(identifier: id, content: c, trigger: nil))
    }

    func retirerNotification(id: String) {
        UNUserNotificationCenter.current().removeDeliveredNotifications(withIdentifiers: [id])
    }
}

/// Le contrôleur affiché tout en haut (pour présenter le lecteur de QR code, le partage…).
enum Ecrans {
    static func controleurDuHaut() -> UIViewController? {
        let scenes = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }
        let fenetre = scenes.flatMap { $0.windows }.first { $0.isKeyWindow } ?? scenes.first?.windows.first
        var haut = fenetre?.rootViewController
        while let suivant = haut?.presentedViewController { haut = suivant }
        return haut
    }
}
