import Foundation
import Network

/// Relais du serveur Flux (Cloudflare) : on n'y entre qu'en WebSocket, alors qu'URLSession veut une connexion TCP
/// ordinaire pour poser TLS (avec la clé du PC Flux vérifiée par FluxLite).
///
/// Le pont écoute sur 127.0.0.1 ; chaque connexion locale ouvre une WebSocket wss://relais/relais/CLÉ, s'y présente
/// (« FLUXRELAIS/1 CLIENT CLÉ ») puis recopie les octets dans les deux sens. Le relais ne voit que du TLS chiffré
/// de bout en bout entre l'iPhone et le PC Flux. Même protocole que PontWs.java (Android).
final class PontRelais {
    private static var ponts = [String: PontRelais]()
    private static let verrou = NSLock()
    private static var erreur: (String, Date)?

    private let relais: String
    private let cle: String
    private let ecoute: NWListener
    private let file = DispatchQueue(label: "fluxlite.pont")
    private var port = 0

    /// Dernière erreur annoncée par le relais (PC Flux hors ligne…), pendant 30 s.
    static func derniereErreur() -> String? {
        verrou.lock(); defer { verrou.unlock() }
        guard let (m, t) = erreur, Date().timeIntervalSince(t) < 30 else { return nil }
        return m
    }

    fileprivate static func noterErreur(_ m: String) {
        verrou.lock(); erreur = (m, Date()); verrou.unlock()
    }

    /// Boucle locale vers ce relais pour cette clé (réutilisée tant qu'elle écoute). fini(port, nil) ou fini(0, erreur).
    static func ouvrir(relais: String, cle: String, fini: @escaping (Int, String?) -> Void) {
        let id = relais + "|" + cle
        verrou.lock()
        if let p = ponts[id], p.port > 0, p.ecoute.state == .ready {
            verrou.unlock()
            fini(p.port, nil)
            return
        }
        ponts[id]?.ecoute.cancel()
        ponts[id] = nil
        verrou.unlock()
        guard relais.hasPrefix("wss://") || relais.hasPrefix("ws://") else {
            fini(0, "Ce relais n'est pas pris en charge sur iPhone (relais du serveur Flux seulement).")
            return
        }
        do {
            let p = try PontRelais(relais: relais, cle: cle)
            p.demarrer { port, erreur in
                if port > 0 {
                    verrou.lock(); ponts[id] = p; verrou.unlock()
                }
                fini(port, erreur)
            }
        } catch {
            fini(0, "Impossible d'ouvrir la connexion locale vers le relais (\(error.localizedDescription)).")
        }
    }

    private init(relais: String, cle: String) throws {
        self.relais = relais.hasSuffix("/") ? String(relais.dropLast()) : relais
        self.cle = cle
        let parametres = NWParameters.tcp
        parametres.requiredLocalEndpoint = NWEndpoint.hostPort(host: "127.0.0.1", port: .any)
        parametres.allowLocalEndpointReuse = true
        ecoute = try NWListener(using: parametres)
    }

    private func demarrer(fini: @escaping (Int, String?) -> Void) {
        var fait = false
        ecoute.stateUpdateHandler = { [weak self] etat in
            guard let self = self else { return }
            switch etat {
            case .ready:
                if !fait, let p = self.ecoute.port?.rawValue {
                    fait = true
                    self.port = Int(p)
                    fini(Int(p), nil)
                }
            case .failed(let e):
                self.port = 0
                if !fait { fait = true; fini(0, "Connexion locale vers le relais impossible (\(e)).") }
            case .cancelled:
                self.port = 0
            default:
                break
            }
        }
        ecoute.newConnectionHandler = { [weak self] locale in
            guard let self = self else { locale.cancel(); return }
            Tunnel(locale: locale, relais: self.relais, cle: self.cle).demarrer()
        }
        ecoute.start(queue: file)
    }
}

/// Une connexion locale <-> une WebSocket du relais.
private final class Tunnel {
    private static var gardes = [ObjectIdentifier: Tunnel]()
    private static let verrou = NSLock()

    private let locale: NWConnection
    private let ws: URLSessionWebSocketTask
    private let file = DispatchQueue(label: "fluxlite.tunnel")
    private let cle: String
    private var ferme = false
    private var presentation = Data()
    private var minuterie: DispatchSourceTimer?
    private var dernierSigne = Date()

    init(locale: NWConnection, relais: String, cle: String) {
        self.locale = locale
        self.cle = cle
        let url = URL(string: relais + "/relais/" + cle)!
        var r = URLRequest(url: url, timeoutInterval: 15)
        r.setValue("FluxLite-iOS", forHTTPHeaderField: "User-Agent")
        ws = URLSession.shared.webSocketTask(with: r)
        ws.maximumMessageSize = 16 * 1024 * 1024
    }

    func demarrer() {
        Tunnel.verrou.lock(); Tunnel.gardes[ObjectIdentifier(self)] = self; Tunnel.verrou.unlock()
        locale.stateUpdateHandler = { [weak self] etat in
            switch etat {
            case .failed, .cancelled: self?.fermer()
            default: break
            }
        }
        locale.start(queue: file)
        ws.resume()
        // Présentation au relais, en binaire comme les données (le relais attend une ligne puis « OK »).
        ws.send(.data(Data("FLUXRELAIS/1 CLIENT \(cle)\n".utf8))) { [weak self] e in
            if e != nil {
                PontRelais.noterErreur("Le relais Flux est injoignable. Vérifiez la connexion Internet du téléphone.")
                self?.fermer()
            }
        }
        lireWs()
        // Maintien en vie : « PING » toutes les 30 s (le serveur répond « PONG » sans réveiller le relais)
        let t = DispatchSource.makeTimerSource(queue: file)
        t.schedule(deadline: .now() + 30, repeating: 30)
        t.setEventHandler { [weak self] in
            guard let self = self else { return }
            if Date().timeIntervalSince(self.dernierSigne) > 95 { self.fermer(); return }
            self.ws.send(.string("PING")) { _ in }
        }
        t.resume()
        minuterie = t
    }

    /// Relais -> téléphone. Avant « OK » : réponse du relais à la présentation.
    private func lireWs() {
        ws.receive { [weak self] resultat in
            guard let self = self else { return }
            self.file.async {
                switch resultat {
                case .failure:
                    if !self.pret {
                        PontRelais.noterErreur("Le relais Flux est injoignable. Vérifiez la connexion Internet du téléphone.")
                    }
                    self.fermer()
                case .success(let message):
                    self.dernierSigne = Date()
                    switch message {
                    case .data(let d): self.recu(d)
                    case .string: break   // « PONG »
                    @unknown default: break
                    }
                    if !self.ferme { self.lireWs() }
                }
            }
        }
    }

    private var pret = false

    private func recu(_ d: Data) {
        if pret {
            locale.send(content: d, completion: .contentProcessed { [weak self] e in if e != nil { self?.fermer() } })
            return
        }
        presentation.append(d)
        guard let fin = presentation.firstIndex(of: 0x0A) else {
            if presentation.count > 4096 { fermer() }
            return
        }
        let ligne = String(decoding: presentation[presentation.startIndex..<fin], as: UTF8.self)
            .trimmingCharacters(in: .whitespacesAndNewlines)
        let reste = presentation[presentation.index(after: fin)...]
        presentation = Data()
        if ligne == "OK" {
            pret = true
            if !reste.isEmpty { recu(Data(reste)) }
            lireLocale()
        } else {
            // « ERREUR 404 Ce PC Flux n'est pas connecté au relais. »
            let parties = ligne.split(separator: " ", maxSplits: 2)
            let m = parties.count > 2 ? String(parties[2]) : "Le relais Flux refuse la connexion."
            PontRelais.noterErreur(m)
            fermer()
        }
    }

    /// Téléphone -> relais.
    private func lireLocale() {
        locale.receive(minimumIncompleteLength: 1, maximumLength: 65536) { [weak self] d, _, fini, e in
            guard let self = self else { return }
            if let d = d, !d.isEmpty {
                self.ws.send(.data(d)) { [weak self] e in if e != nil { self?.fermer() } }
            }
            if fini || e != nil { self.fermer(); return }
            self.lireLocale()
        }
    }

    private func fermer() {
        file.async { [weak self] in
            guard let self = self, !self.ferme else { return }
            self.ferme = true
            self.minuterie?.cancel()
            self.ws.cancel(with: .normalClosure, reason: nil)
            self.locale.cancel()
            Tunnel.verrou.lock(); Tunnel.gardes[ObjectIdentifier(self)] = nil; Tunnel.verrou.unlock()
        }
    }
}
