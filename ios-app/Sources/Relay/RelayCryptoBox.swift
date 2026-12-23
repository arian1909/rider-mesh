import CryptoKit
import Foundation

/// Zero-hosting end-to-end encryption for KONVOX Serverless Relay (byte-identical to Android).
enum RelayCryptoBox {
    static let envelopeVersion: UInt8 = 0xA2
    static let ivBytes = 12
    static let tagBytes = 16
    static let minEnvelopeBytes = 1 + ivBytes + tagBytes

    static func deriveKey(convoyId: String, pinVerifier: String) -> Data {
        let raw = "RM2-AES256-KEY|\(convoyId.trimmingCharacters(in: .whitespaces).uppercased())|\(pinVerifier.trimmingCharacters(in: .whitespaces).lowercased())"
        return Data(SHA256.hash(data: Data(raw.utf8)))
    }

    static func deriveRoomHex(convoyId: String, pinVerifier: String) -> String {
        let raw = "RM2-TOPIC|\(convoyId.trimmingCharacters(in: .whitespaces).uppercased())|\(pinVerifier.trimmingCharacters(in: .whitespaces).lowercased())"
        let digest = SHA256.hash(data: Data(raw.utf8))
        let hex = digest.map { String(format: "%02x", $0) }.joined()
        return String(hex.prefix(24))
    }

    static func deriveTopic(convoyId: String, pinVerifier: String) -> String {
        "ridermesh/v2/\(deriveRoomHex(convoyId: convoyId, pinVerifier: pinVerifier))"
    }

    static func encrypt(plaintext: Data, key32: Data, fixedIv12: Data? = nil) -> Data? {
        guard key32.count == 32 else { return nil }
        let symKey = SymmetricKey(data: key32)
        do {
            let nonce: AES.GCM.Nonce
            if let fixedIv12 {
                guard fixedIv12.count == ivBytes else { return nil }
                nonce = try AES.GCM.Nonce(data: fixedIv12)
            } else {
                nonce = AES.GCM.Nonce()
            }
            let sealed = try AES.GCM.seal(plaintext, using: symKey, nonce: nonce)
            guard let combined = sealed.combined else { return nil }
            var out = Data(capacity: 1 + combined.count)
            out.append(envelopeVersion)
            out.append(combined)
            return out
        } catch {
            return nil
        }
    }

    static func decrypt(envelope: Data, key32: Data) -> Data? {
        guard key32.count == 32, envelope.count >= minEnvelopeBytes else { return nil }
        guard envelope.first == envelopeVersion else { return nil }
        do {
            let combined = envelope.subdata(in: 1..<envelope.count)
            let box = try AES.GCM.SealedBox(combined: combined)
            return try AES.GCM.open(box, using: SymmetricKey(data: key32))
        } catch {
            return nil
        }
    }
}
