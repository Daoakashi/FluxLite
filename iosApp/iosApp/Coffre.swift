import Foundation
import CryptoKit
import Security

/// Jeton de session chiffré (AES-GCM) avec une clé gardée dans le trousseau iOS, propre à cet appareil
/// (jamais sauvegardée dans iCloud ni transférée vers un autre iPhone).
enum Coffre {
    private static let service = "com.daoakashi.fluxlite"
    private static let compte = "cle_session"

    private static func cle() -> SymmetricKey? {
        let requete: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: service,
            kSecAttrAccount as String: compte,
            kSecReturnData as String: true,
        ]
        var resultat: AnyObject?
        if SecItemCopyMatching(requete as CFDictionary, &resultat) == errSecSuccess, let d = resultat as? Data {
            return SymmetricKey(data: d)
        }
        let nouvelle = SymmetricKey(size: .bits256)
        let d = nouvelle.withUnsafeBytes { Data($0) }
        let ajout: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: service,
            kSecAttrAccount as String: compte,
            kSecValueData as String: d,
            kSecAttrAccessible as String: kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly,
        ]
        switch SecItemAdd(ajout as CFDictionary, nil) {
        case errSecSuccess: return nouvelle
        case errSecDuplicateItem: return cle()   // créée entre-temps
        default: return nil
        }
    }

    static func chiffrer(_ texte: String) -> String {
        guard let k = cle(), let boite = try? AES.GCM.seal(Data(texte.utf8), using: k), let d = boite.combined else {
            return ""
        }
        return d.base64EncodedString()
    }

    static func dechiffrer(_ donnees: String) -> String? {
        guard let brut = Data(base64Encoded: donnees), let k = cle(),
              let boite = try? AES.GCM.SealedBox(combined: brut),
              let clair = try? AES.GCM.open(boite, using: k) else { return nil }
        return String(data: clair, encoding: .utf8)
    }
}
