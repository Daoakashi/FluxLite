import UIKit
import AVFoundation

/// Lecteur de QR code (caméra) : le code affiché par Flux (page FluxLite) relie l'iPhone au PC Flux.
final class LecteurQr: UIViewController, AVCaptureMetadataOutputObjectsDelegate {
    private let session = AVCaptureSession()
    private var apercu: AVCaptureVideoPreviewLayer?
    private var fini: ((String?) -> Void)?
    private var termine = false

    static func ouvrir(fini: @escaping (String?) -> Void, echec: @escaping () -> Void) {
        let lancer = {
            guard let haut = Ecrans.controleurDuHaut(), AVCaptureDevice.default(for: .video) != nil else { echec(); return }
            let l = LecteurQr()
            l.fini = fini
            l.modalPresentationStyle = .fullScreen
            haut.present(l, animated: true)
        }
        switch AVCaptureDevice.authorizationStatus(for: .video) {
        case .authorized: lancer()
        case .notDetermined:
            AVCaptureDevice.requestAccess(for: .video) { ok in
                DispatchQueue.main.async { ok ? lancer() : echec() }
            }
        default: echec()
        }
    }

    override func viewDidLoad() {
        super.viewDidLoad()
        view.backgroundColor = .black
        guard let camera = AVCaptureDevice.default(for: .video),
              let entree = try? AVCaptureDeviceInput(device: camera), session.canAddInput(entree) else {
            terminer(nil)
            return
        }
        session.addInput(entree)
        let sortie = AVCaptureMetadataOutput()
        if session.canAddOutput(sortie) {
            session.addOutput(sortie)
            sortie.setMetadataObjectsDelegate(self, queue: .main)
            sortie.metadataObjectTypes = [.qr]
        }
        let a = AVCaptureVideoPreviewLayer(session: session)
        a.videoGravity = .resizeAspectFill
        view.layer.addSublayer(a)
        apercu = a

        let cadre = UIView()
        cadre.layer.borderColor = UIColor(red: 0.18, green: 0.48, blue: 1, alpha: 1).cgColor
        cadre.layer.borderWidth = 3
        cadre.layer.cornerRadius = 24
        cadre.translatesAutoresizingMaskIntoConstraints = false
        view.addSubview(cadre)

        let texte = UILabel()
        texte.text = "Visez le QR code affiché par Flux\n(onglet Réglages › FluxLite)"
        texte.numberOfLines = 0
        texte.textAlignment = .center
        texte.textColor = .white
        texte.font = .systemFont(ofSize: 16, weight: .medium)
        texte.translatesAutoresizingMaskIntoConstraints = false
        view.addSubview(texte)

        let annuler = UIButton(type: .system)
        annuler.setTitle("Annuler", for: .normal)
        annuler.titleLabel?.font = .systemFont(ofSize: 17, weight: .semibold)
        annuler.tintColor = .white
        annuler.backgroundColor = UIColor(white: 1, alpha: 0.18)
        annuler.layer.cornerRadius = 22
        annuler.contentEdgeInsets = UIEdgeInsets(top: 10, left: 28, bottom: 10, right: 28)
        annuler.translatesAutoresizingMaskIntoConstraints = false
        annuler.addTarget(self, action: #selector(toucheAnnuler), for: .touchUpInside)
        view.addSubview(annuler)

        NSLayoutConstraint.activate([
            cadre.centerXAnchor.constraint(equalTo: view.centerXAnchor),
            cadre.centerYAnchor.constraint(equalTo: view.centerYAnchor, constant: -30),
            cadre.widthAnchor.constraint(equalToConstant: 250),
            cadre.heightAnchor.constraint(equalToConstant: 250),
            texte.topAnchor.constraint(equalTo: cadre.bottomAnchor, constant: 24),
            texte.leadingAnchor.constraint(equalTo: view.leadingAnchor, constant: 24),
            texte.trailingAnchor.constraint(equalTo: view.trailingAnchor, constant: -24),
            annuler.centerXAnchor.constraint(equalTo: view.centerXAnchor),
            annuler.bottomAnchor.constraint(equalTo: view.safeAreaLayoutGuide.bottomAnchor, constant: -24),
        ])
        DispatchQueue.global(qos: .userInitiated).async { [session] in session.startRunning() }
    }

    override func viewDidLayoutSubviews() {
        super.viewDidLayoutSubviews()
        apercu?.frame = view.bounds
        if let connexion = apercu?.connection, connexion.isVideoOrientationSupported {
            switch view.window?.windowScene?.interfaceOrientation {
            case .landscapeLeft: connexion.videoOrientation = .landscapeLeft
            case .landscapeRight: connexion.videoOrientation = .landscapeRight
            case .portraitUpsideDown: connexion.videoOrientation = .portraitUpsideDown
            default: connexion.videoOrientation = .portrait
            }
        }
    }

    @objc private func toucheAnnuler() { terminer(nil) }

    func metadataOutput(_ output: AVCaptureMetadataOutput, didOutput objets: [AVMetadataObject],
                        from connection: AVCaptureConnection) {
        guard let code = objets.compactMap({ $0 as? AVMetadataMachineReadableCodeObject }).first?.stringValue else { return }
        UINotificationFeedbackGenerator().notificationOccurred(.success)
        terminer(code)
    }

    private func terminer(_ code: String?) {
        if termine { return }
        termine = true
        DispatchQueue.global(qos: .userInitiated).async { [session] in session.stopRunning() }
        let rappel = fini
        fini = nil
        dismiss(animated: true) { rappel?(code) }
        if presentingViewController == nil { rappel?(code) }
    }
}
