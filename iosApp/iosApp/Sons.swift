import AVFoundation

/// Sons de l'alarme (bips des délais d'entrée / de sortie, sirène). Catégorie « lecture » : le son passe même
/// quand l'iPhone est en mode silencieux, au volume du téléphone.
final class Sons {
    static let shared = Sons()
    private var sortie: AVAudioPlayer?
    private var entree: AVAudioPlayer?
    private var sirene: AVAudioPlayer?

    private func lecteur(_ nom: String) -> AVAudioPlayer? {
        guard let url = Bundle.main.url(forResource: nom, withExtension: "wav") else { return nil }
        let l = try? AVAudioPlayer(contentsOf: url)
        l?.prepareToPlay()
        return l
    }

    func charger() {
        DispatchQueue.main.async {
            if self.sortie != nil { return }
            try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .default, options: [.duckOthers])
            self.sortie = self.lecteur("alarme_sortie")
            self.entree = self.lecteur("alarme_entree")
            self.sirene = self.lecteur("alarme_sirene")
            self.sirene?.numberOfLoops = -1
        }
    }

    private func actif() {
        try? AVAudioSession.sharedInstance().setActive(true)
    }

    func bip(entree estEntree: Bool) {
        DispatchQueue.main.async {
            guard let l = estEntree ? self.entree : self.sortie else { return }
            self.actif()
            l.currentTime = 0
            l.play()
        }
    }

    func sirene(marche: Bool) {
        DispatchQueue.main.async {
            guard let l = self.sirene else { return }
            if marche {
                self.actif()
                l.currentTime = 0
                l.play()
            } else {
                l.stop()
                try? AVAudioSession.sharedInstance().setActive(false, options: [.notifyOthersOnDeactivation])
            }
        }
    }
}
