import Foundation
import Network
import FluxLiteKit

/// Requête ou vidéo en cours (annulable depuis Kotlin).
final class TacheAnnulable: NSObject, Annulable {
    private let annulation: () -> Void
    init(_ annulation: @escaping () -> Void) { self.annulation = annulation }
    func annuler() { annulation() }
}

/// HTTPS vers le PC Flux avec URLSession. Le certificat présenté est passé au code Kotlin, qui vérifie la clé du
/// PC Flux (épinglage) : sans la bonne clé, la connexion est refusée avant tout envoi.
final class Reseau: NSObject, URLSessionDataDelegate {
    static let shared = Reseau()

    private final class Suivi {
        let verifier: (Data) -> Bool
        var cleRefusee = false
        var code = 0
        var corps = Data()
        let enContinu: ((Data) -> Void)?
        let fin: (Int, Data?, String?, Bool) -> Void
        init(verifier: @escaping (Data) -> Bool, enContinu: ((Data) -> Void)?,
             fin: @escaping (Int, Data?, String?, Bool) -> Void) {
            self.verifier = verifier
            self.enContinu = enContinu
            self.fin = fin
        }
    }

    private var suivis = [Int: Suivi]()
    private let verrou = NSLock()
    private let file: OperationQueue = {
        let f = OperationQueue()
        f.maxConcurrentOperationCount = 1
        f.name = "fluxlite.reseau"
        return f
    }()

    private lazy var session: URLSession = {
        let c = URLSessionConfiguration.ephemeral
        c.httpMaximumConnectionsPerHost = 6
        c.timeoutIntervalForResource = 24 * 3600   // vidéo en direct : pas de limite totale
        c.requestCachePolicy = .reloadIgnoringLocalCacheData
        c.urlCache = nil
        c.httpCookieStorage = nil
        c.waitsForConnectivity = false
        return URLSession(configuration: c, delegate: self, delegateQueue: file)
    }()

    private func suivi(_ tache: URLSessionTask) -> Suivi? {
        verrou.lock(); defer { verrou.unlock() }
        return suivis[tache.taskIdentifier]
    }

    private func demarrer(_ r: URLRequest, _ s: Suivi) -> Annulable {
        let tache = session.dataTask(with: r)
        verrou.lock(); suivis[tache.taskIdentifier] = s; verrou.unlock()
        tache.resume()
        return TacheAnnulable { tache.cancel() }
    }

    func requete(url: String, methode: String, entetes: [String: String], corps: Data?, delai: Double,
                 verifier: @escaping (Data) -> Bool, fini: @escaping (Int, Data?, String?, Bool) -> Void) -> Annulable {
        guard let u = URL(string: url) else {
            fini(0, nil, "Adresse du serveur invalide.", false)
            return TacheAnnulable {}
        }
        var r = URLRequest(url: u, cachePolicy: .reloadIgnoringLocalCacheData, timeoutInterval: max(8, delai))
        r.httpMethod = methode
        for (k, v) in entetes { r.setValue(v, forHTTPHeaderField: k) }
        if let corps = corps, methode != "GET" { r.httpBody = corps }
        return demarrer(r, Suivi(verifier: verifier, enContinu: nil, fin: fini))
    }

    func flux(url: String, entetes: [String: String], verifier: @escaping (Data) -> Bool,
              donnees: @escaping (Data) -> Void, fin: @escaping (Int, String?, Bool) -> Void) -> Annulable {
        guard let u = URL(string: url) else {
            fin(0, "Adresse du serveur invalide.", false)
            return TacheAnnulable {}
        }
        var r = URLRequest(url: u, cachePolicy: .reloadIgnoringLocalCacheData, timeoutInterval: 25)
        for (k, v) in entetes { r.setValue(v, forHTTPHeaderField: k) }
        return demarrer(r, Suivi(verifier: verifier, enContinu: donnees) { code, _, erreur, cle in fin(code, erreur, cle) })
    }

    // MARK: URLSessionDelegate

    /// Certificat du PC Flux : accepté seulement si sa clé publique correspond à la clé enregistrée.
    func urlSession(_ session: URLSession, task: URLSessionTask, didReceive challenge: URLAuthenticationChallenge,
                    completionHandler: @escaping (URLSession.AuthChallengeDisposition, URLCredential?) -> Void) {
        guard challenge.protectionSpace.authenticationMethod == NSURLAuthenticationMethodServerTrust,
              let confiance = challenge.protectionSpace.serverTrust else {
            completionHandler(.performDefaultHandling, nil)
            return
        }
        var der: Data?
        if #available(iOS 15.0, *) {
            if let chaine = SecTrustCopyCertificateChain(confiance) as? [SecCertificate], let premier = chaine.first {
                der = SecCertificateCopyData(premier) as Data
            }
        } else if let premier = SecTrustGetCertificateAtIndex(confiance, 0) {
            der = SecCertificateCopyData(premier) as Data
        }
        guard let s = suivi(task), let der = der, s.verifier(der) else {
            suivi(task)?.cleRefusee = true
            completionHandler(.cancelAuthenticationChallenge, nil)
            return
        }
        completionHandler(.useCredential, URLCredential(trust: confiance))
    }

    func urlSession(_ session: URLSession, dataTask: URLSessionDataTask, didReceive reponse: URLResponse,
                    completionHandler: @escaping (URLSession.ResponseDisposition) -> Void) {
        let code = (reponse as? HTTPURLResponse)?.statusCode ?? 0
        suivi(dataTask)?.code = code
        // Vidéo refusée (trop de spectateurs, caméra inconnue…) : inutile de lire la suite
        if let s = suivi(dataTask), s.enContinu != nil, code >= 400 {
            completionHandler(.cancel)
            return
        }
        completionHandler(.allow)
    }

    func urlSession(_ session: URLSession, dataTask: URLSessionDataTask, didReceive donnees: Data) {
        guard let s = suivi(dataTask) else { return }
        if let enContinu = s.enContinu { enContinu(donnees) } else { s.corps.append(donnees) }
    }

    func urlSession(_ session: URLSession, task: URLSessionTask, didCompleteWithError erreur: Error?) {
        verrou.lock()
        let s = suivis.removeValue(forKey: task.taskIdentifier)
        verrou.unlock()
        guard let s = s else { return }
        if s.cleRefusee {
            s.fin(0, nil, nil, true)
            return
        }
        if let e = erreur as NSError?, !(s.enContinu != nil && s.code >= 400 && e.code == NSURLErrorCancelled) {
            if e.code == NSURLErrorCancelled && s.enContinu != nil {
                s.fin(s.code, nil, nil, false)   // vidéo fermée par l'appli
                return
            }
            s.fin(0, nil, Reseau.message(e, url: task.originalRequest?.url), false)
            return
        }
        s.fin(s.code, s.corps, nil, false)
    }

    /// Message clair pour l'utilisateur.
    static func message(_ e: NSError, url: URL?) -> String {
        if url?.host == "127.0.0.1", let r = PontRelais.derniereErreur() { return r }
        switch e.code {
        case NSURLErrorCannotFindHost, NSURLErrorDNSLookupFailed:
            return "Adresse introuvable. Vérifiez l'adresse du serveur."
        case NSURLErrorCannotConnectToHost, NSURLErrorNetworkConnectionLost, NSURLErrorNotConnectedToInternet:
            return "Serveur injoignable. Le PC Flux est-il allumé, et le téléphone connecté ?"
        case NSURLErrorTimedOut:
            return "Le serveur ne répond pas (délai dépassé)."
        case NSURLErrorSecureConnectionFailed, NSURLErrorServerCertificateUntrusted, NSURLErrorServerCertificateHasBadDate,
             NSURLErrorServerCertificateNotYetValid, NSURLErrorServerCertificateHasUnknownRoot:
            return "Connexion sécurisée impossible avec ce serveur."
        case NSURLErrorCancelled:
            return "Connexion interrompue."
        default:
            return "Problème de réseau : \(e.localizedDescription)"
        }
    }

    /// Le PC Flux répond-il sur le réseau local ? Connexion TCP d'essai, abandonnée après `delaiMs`.
    static func sonder(hote: String, port: Int, delaiMs: Int, fini: @escaping (Bool) -> Void) {
        guard let p = NWEndpoint.Port(rawValue: UInt16(clamping: port)) else { fini(false); return }
        let h = hote.hasPrefix("[") ? String(hote.dropFirst().dropLast()) : hote
        let c = NWConnection(host: NWEndpoint.Host(h), port: p, using: .tcp)
        let file = DispatchQueue(label: "fluxlite.sonde")
        var fait = false
        let finir: (Bool) -> Void = { ok in
            if fait { return }
            fait = true
            c.cancel()
            fini(ok)
        }
        c.stateUpdateHandler = { etat in
            switch etat {
            case .ready: finir(true)
            case .failed, .waiting, .cancelled: finir(false)
            default: break
            }
        }
        c.start(queue: file)
        file.asyncAfter(deadline: .now() + .milliseconds(delaiMs)) { finir(false) }
    }
}
