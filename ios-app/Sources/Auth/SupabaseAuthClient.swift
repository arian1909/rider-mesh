import CryptoKit
import Foundation

struct AuthSession: Codable, Equatable {
    let userId: String
    let email: String
    let accessToken: String
    let refreshToken: String
    let authProvider: String
    let expiresAtEpochSec: Int64
}

struct RiderRegistrationProfile: Codable, Equatable {
    let userId: String
    let email: String
    var displayName: String
    var bikeModel: String
    var bloodType: String
    var emergencyContact: String
    let authProvider: String

    var medicalSosTag: String {
        var parts: [String] = []
        if !bloodType.trimmingCharacters(in: .whitespaces).isEmpty && bloodType != "-" {
            parts.append("Gol.\(bloodType)")
        }
        if !emergencyContact.trimmingCharacters(in: .whitespaces).isEmpty {
            parts.append(emergencyContact)
        }
        return String(parts.joined(separator: " ").prefix(24))
    }
}

enum AuthActionResult<T> {
    case success(T)
    case needsOtpConfirmation(String)
    case failure(String)
}

enum SupabaseAuthClient {
    static let projectURL = "https://stluftkjamodsbbipwzp.supabase.co"
    static let publishableKey = "sb_publishable_zjdc6RoZR-XGhAfliOuHOQ_8a7xPNbN"
    static let redirectUri = "konvox://auth-callback"

    static func generateCodeVerifier() -> String {
        var bytes = [UInt8](repeating: 0, count: 32)
        _ = SecRandomCopyBytes(kSecRandomDefault, bytes.count, &bytes)
        return base64UrlEncode(Data(bytes))
    }

    static func computeS256Challenge(_ verifier: String) -> String {
        let digest = SHA256.hash(data: Data(verifier.utf8))
        return base64UrlEncode(Data(digest))
    }

    static func buildGooglePkceAuthorizeURL(codeChallenge: String) -> URL? {
        var comps = URLComponents(string: "\(projectURL)/auth/v1/authorize")
        comps?.queryItems = [
            URLQueryItem(name: "provider", value: "google"),
            URLQueryItem(name: "redirect_to", value: redirectUri),
            URLQueryItem(name: "code_challenge", value: codeChallenge),
            URLQueryItem(name: "code_challenge_method", value: "s256")
        ]
        return comps?.url
    }

    static func extractAuthCode(from callbackURL: URL) -> String? {
        URLComponents(url: callbackURL, resolvingAgainstBaseURL: false)?
            .queryItems?
            .first(where: { $0.name == "code" })?
            .value
    }

    static func isGoogleProviderEnabled() async -> Bool {
        guard let url = URL(string: "\(projectURL)/auth/v1/settings") else { return false }
        var req = URLRequest(url: url, timeoutInterval: 8)
        req.httpMethod = "GET"
        req.setValue(publishableKey, forHTTPHeaderField: "apikey")
        do {
            let (data, resp) = try await URLSession.shared.data(for: req)
            guard let http = resp as? HTTPURLResponse, (200...299).contains(http.statusCode) else {
                return false
            }
            if let obj = try JSONSerialization.jsonObject(with: data) as? [String: Any],
               let ext = obj["external"] as? [String: Any],
               let google = ext["google"] as? Bool {
                return google
            }
            return false
        } catch {
            return false
        }
    }

    static func signInWithEmailPassword(email: String, password: String) async -> AuthActionResult<AuthSession> {
        let payload: [String: Any] = ["email": email.trimmingCharacters(in: .whitespaces), "password": password]
        let (code, data) = await request(method: "POST", urlStr: "\(projectURL)/auth/v1/token?grant_type=password", bodyDict: payload, bearerToken: nil)
        return parseSession(statusCode: code, data: data, fallbackEmail: email, provider: "email")
    }

    static func signUpWithEmailPassword(email: String, password: String) async -> AuthActionResult<AuthSession> {
        let cleanEmail = email.trimmingCharacters(in: .whitespaces)
        let payload: [String: Any] = ["email": cleanEmail, "password": password]
        let (code, data) = await request(method: "POST", urlStr: "\(projectURL)/auth/v1/signup", bodyDict: payload, bearerToken: nil)
        if (200...299).contains(code),
           let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
           obj["access_token"] == nil {
            return .needsOtpConfirmation(cleanEmail)
        }
        return parseSession(statusCode: code, data: data, fallbackEmail: cleanEmail, provider: "email")
    }

    static func verifyEmailOtp(email: String, token: String) async -> AuthActionResult<AuthSession> {
        let cleanEmail = email.trimmingCharacters(in: .whitespaces)
        let payload: [String: Any] = ["email": cleanEmail, "token": token.trimmingCharacters(in: .whitespaces), "type": "signup"]
        let (code, data) = await request(method: "POST", urlStr: "\(projectURL)/auth/v1/verify", bodyDict: payload, bearerToken: nil)
        return parseSession(statusCode: code, data: data, fallbackEmail: cleanEmail, provider: "email")
    }

    static func exchangePkceCode(authCode: String, codeVerifier: String) async -> AuthActionResult<AuthSession> {
        let payload: [String: Any] = ["auth_code": authCode, "code_verifier": codeVerifier]
        let (code, data) = await request(method: "POST", urlStr: "\(projectURL)/auth/v1/token?grant_type=pkce", bodyDict: payload, bearerToken: nil)
        return parseSession(statusCode: code, data: data, fallbackEmail: "", provider: "google")
    }

    static func fetchRiderProfile(userId: String, accessToken: String) async -> RiderRegistrationProfile? {
        let (code, data) = await request(
            method: "GET",
            urlStr: "\(projectURL)/rest/v1/rider_profiles?user_id=eq.\(userId)&select=*",
            bodyDict: nil,
            bearerToken: accessToken
        )
        guard (200...299).contains(code),
              let rows = try? JSONSerialization.jsonObject(with: data) as? [[String: Any]],
              let first = rows.first else {
            return nil
        }
        return RiderRegistrationProfile(
            userId: (first["user_id"] as? String) ?? userId,
            email: (first["email"] as? String) ?? "",
            displayName: (first["display_name"] as? String) ?? "",
            bikeModel: (first["bike_model"] as? String) ?? "",
            bloodType: (first["blood_type"] as? String) ?? "",
            emergencyContact: (first["emergency_contact"] as? String) ?? "",
            authProvider: (first["auth_provider"] as? String) ?? "email"
        )
    }

    static func upsertRiderProfile(
        _ profile: RiderRegistrationProfile,
        accessToken: String
    ) async -> AuthActionResult<RiderRegistrationProfile> {
        let payload: [String: Any] = [
            "user_id": profile.userId,
            "email": profile.email.trimmingCharacters(in: .whitespaces),
            "display_name": String(profile.displayName.trimmingCharacters(in: .whitespaces).prefix(40)),
            "bike_model": String(profile.bikeModel.trimmingCharacters(in: .whitespaces).prefix(40)),
            "blood_type": String(profile.bloodType.trimmingCharacters(in: .whitespaces).prefix(8)),
            "emergency_contact": String(profile.emergencyContact.trimmingCharacters(in: .whitespaces).prefix(40)),
            "auth_provider": profile.authProvider
        ]
        let (code, data) = await request(
            method: "POST",
            urlStr: "\(projectURL)/rest/v1/rider_profiles",
            bodyDict: payload,
            bearerToken: accessToken,
            extraHeaders: ["Prefer": "resolution=merge-duplicates,return=representation"]
        )
        if (200...299).contains(code) {
            return .success(profile)
        }
        return .failure(extractError(data: data, fallback: "Cloud sync failed (\(code))"))
    }

    private static func base64UrlEncode(_ data: Data) -> String {
        data.base64EncodedString()
            .replacingOccurrences(of: "+", with: "-")
            .replacingOccurrences(of: "/", with: "_")
            .replacingOccurrences(of: "=", with: "")
    }

    private static func parseSession(statusCode: Int, data: Data, fallbackEmail: String, provider: String) -> AuthActionResult<AuthSession> {
        guard (200...299).contains(statusCode) else {
            return .failure(extractError(data: data, fallback: "Auth error (\(statusCode))"))
        }
        guard let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
              let accessToken = obj["access_token"] as? String,
              let userObj = obj["user"] as? [String: Any],
              let uid = userObj["id"] as? String else {
            return .failure("Missing session payload")
        }
        let refreshToken = (obj["refresh_token"] as? String) ?? ""
        let expiresIn = (obj["expires_in"] as? Int64) ?? 3600
        let email = (userObj["email"] as? String)?.isEmpty == false ? (userObj["email"] as! String) : fallbackEmail
        let meta = userObj["app_metadata"] as? [String: Any]
        let prov = (meta?["provider"] as? String) ?? provider
        let nowSec = Int64(Date().timeIntervalSince1970)
        return .success(AuthSession(
            userId: uid,
            email: email,
            accessToken: accessToken,
            refreshToken: refreshToken,
            authProvider: prov,
            expiresAtEpochSec: nowSec + expiresIn
        ))
    }

    private static func extractError(data: Data, fallback: String) -> String {
        guard let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any] else { return fallback }
        if let msg = obj["msg"] as? String, !msg.isEmpty { return msg }
        if let desc = obj["error_description"] as? String, !desc.isEmpty { return desc }
        if let message = obj["message"] as? String, !message.isEmpty { return message }
        return fallback
    }

    private static func request(
        method: String,
        urlStr: String,
        bodyDict: [String: Any]?,
        bearerToken: String?,
        extraHeaders: [String: String] = [:]
    ) async -> (Int, Data) {
        guard let url = URL(string: urlStr) else { return (0, Data()) }
        var req = URLRequest(url: url, timeoutInterval: 9)
        req.httpMethod = method
        req.setValue(publishableKey, forHTTPHeaderField: "apikey")
        req.setValue("application/json", forHTTPHeaderField: "Accept")
        if let bearerToken, !bearerToken.isEmpty {
            req.setValue("Bearer \(bearerToken)", forHTTPHeaderField: "Authorization")
        }
        for (k, v) in extraHeaders {
            req.setValue(v, forHTTPHeaderField: k)
        }
        if let bodyDict, let json = try? JSONSerialization.data(withJSONObject: bodyDict) {
            req.setValue("application/json; charset=utf-8", forHTTPHeaderField: "Content-Type")
            req.httpBody = json
        }
        do {
            let (data, resp) = try await URLSession.shared.data(for: req)
            let code = (resp as? HTTPURLResponse)?.statusCode ?? 0
            return (code, data)
        } catch {
            return (0, Data())
        }
    }
}
