import Foundation
import CryptoKit
import Security

final class SecurePairing {
    private let privateKey: P256.KeyAgreement.PrivateKey
    private let nonce: Data
    private var trafficKey: SymmetricKey?
    private var peerPublic: Data?
    private(set) var sas: String?
    private(set) var ready = false

    init() {
        let query: [String: Any] = [kSecClass as String: kSecClassGenericPassword,
                                    kSecAttrService as String: "WatchLinkIdentityV1",
                                    kSecAttrAccount as String: "key",
                                    kSecReturnData as String: true,
                                    kSecMatchLimit as String: kSecMatchLimitOne]
        var item: CFTypeRef?
        if SecItemCopyMatching(query as CFDictionary, &item) == errSecSuccess,
           let data = item as? Data,
           let key = try? P256.KeyAgreement.PrivateKey(rawRepresentation: data) {
            privateKey = key
        } else {
            let key = P256.KeyAgreement.PrivateKey()
            privateKey = key
            let add: [String: Any] = [kSecClass as String: kSecClassGenericPassword,
                                      kSecAttrService as String: "WatchLinkIdentityV1",
                                      kSecAttrAccount as String: "key",
                                      kSecValueData as String: key.rawRepresentation,
                                      kSecAttrAccessible as String: kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly]
            SecItemAdd(add as CFDictionary, nil)
        }
        var bytes = [UInt8](repeating: 0, count: 16)
        _ = SecRandomCopyBytes(kSecRandomDefault, bytes.count, &bytes)
        nonce = Data(bytes)
    }

    func hello() -> [String: Any] {
        Wire.message("hello", ["publicKey": privateKey.publicKey.x963Representation.base64EncodedString(),
                               "nonce": nonce.base64EncodedString()])
    }

    func receiveHello(_ message: [String: Any]) throws -> String {
        guard Wire.valid(message), message["type"] as? String == "hello",
              let payload = message["payload"] as? [String: Any],
              let publicString = payload["publicKey"] as? String,
              let nonceString = payload["nonce"] as? String,
              let remotePublic = Data(base64Encoded: publicString), remotePublic.count == 65,
              let remoteNonce = Data(base64Encoded: nonceString), remoteNonce.count == 16 else { throw Wire.WireError.invalid }
        let remoteKey = try P256.KeyAgreement.PublicKey(x963Representation: remotePublic)
        let shared = try privateKey.sharedSecretFromKeyAgreement(with: remoteKey)
        let sharedData = shared.withUnsafeBytes { Data($0) }
        let material = PairDerivation.derive(shared: sharedData, ownPublic: privateKey.publicKey.x963Representation,
                                             ownNonce: nonce, peerPublic: remotePublic, peerNonce: remoteNonce)
        trafficKey = SymmetricKey(data: material.key)
        sas = material.sas
        peerPublic = remotePublic
        ready = UserDefaults.standard.data(forKey: "trustedPublicKey") == remotePublic
        return sas!
    }

    func confirm() {
        guard let peerPublic, trafficKey != nil else { return }
        UserDefaults.standard.set(peerPublic, forKey: "trustedPublicKey")
        ready = true
    }

    func resetTrust() { UserDefaults.standard.removeObject(forKey: "trustedPublicKey"); ready = false }

    func encrypt(_ message: [String: Any]) throws -> [String: Any] {
        guard ready, let key = trafficKey else { throw Wire.WireError.invalid }
        let iv = AES.GCM.Nonce()
        let sealed = try AES.GCM.seal(Wire.encode(message), using: key, nonce: iv, authenticating: Data("WatchLink-v1".utf8))
        return Wire.message("secure", ["nonce": Data(iv).base64EncodedString(),
                                       "ciphertext": (sealed.ciphertext + sealed.tag).base64EncodedString()])
    }

    func decrypt(_ wrapped: [String: Any]) throws -> [String: Any] {
        guard ready, let key = trafficKey, Wire.valid(wrapped), wrapped["type"] as? String == "secure",
              let payload = wrapped["payload"] as? [String: Any],
              let ivString = payload["nonce"] as? String, let ivData = Data(base64Encoded: ivString), ivData.count == 12,
              let text = payload["ciphertext"] as? String, let encrypted = Data(base64Encoded: text), encrypted.count >= 17 else { throw Wire.WireError.invalid }
        let box = try AES.GCM.SealedBox(nonce: AES.GCM.Nonce(data: ivData),
                                        ciphertext: encrypted.dropLast(16), tag: encrypted.suffix(16))
        let plain = try AES.GCM.open(box, using: key, authenticating: Data("WatchLink-v1".utf8))
        let message = try Wire.decode(plain)
        guard Wire.valid(message) else { throw Wire.WireError.invalid }
        return message
    }

}

enum PairDerivation {
    static func derive(shared: Data, ownPublic: Data, ownNonce: Data,
                       peerPublic: Data, peerNonce: Data) -> (key: Data, sas: String) {
        precondition(shared.count == 32 && ownPublic.count == 65 && peerPublic.count == 65 &&
                     ownNonce.count == 16 && peerNonce.count == 16)
        let ordered = ownPublic.lexicographicallyPrecedes(peerPublic)
            ? ownPublic + ownNonce + peerPublic + peerNonce
            : peerPublic + peerNonce + ownPublic + ownNonce
        let salt = Data(SHA256.hash(data: Data("WatchLink-v1".utf8) + ordered))
        let prk = Data(HMAC<SHA256>.authenticationCode(for: shared, using: SymmetricKey(data: salt)))
        let key = expand(prk, info: Data("traffic".utf8), count: 32)
        let digits = expand(prk, info: Data("sas".utf8), count: 4).reduce(UInt32(0)) { ($0 << 8) | UInt32($1) }
        return (key, String(format: "%06d", digits % 1_000_000))
    }

    private static func expand(_ prk: Data, info: Data, count: Int) -> Data {
        var previous = Data(), result = Data(), index: UInt8 = 1
        while result.count < count {
            previous = Data(HMAC<SHA256>.authenticationCode(for: previous + info + Data([index]), using: SymmetricKey(data: prk)))
            result += previous
            index += 1
        }
        return result.prefix(count)
    }
}
