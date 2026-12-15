import Foundation

/// One identity-only Vibe ID session. Close on sign-out.
public actor FeatureClient {
  public static let privacyCenter = URL(string: "https://vibemarket.pheise.de/account#connections")!
  private let did: String
  private let send: Transport
  private var closed = false

  public init(did: String, grantedScope: String, send: @escaping Transport) throws {
    guard grantedScope == "atproto" else { throw VibeError.invalidInput }
    self.did = try Client(did: did, send: send).did
    self.send = send
  }

  public func close() { closed = true }

  private func ticket(_ value: String) throws -> String {
    guard value.range(of: #"^[A-Za-z0-9_-]{43}$"#, options: .regularExpression) != nil
    else { throw VibeError.invalidInput }
    return value
  }

  private func call(_ action: String, _ args: [String: Any] = [:]) async throws -> [String: Any] {
    guard !closed else { throw VibeError.http(403, "Closed") }
    let body = args.merging(["v": 1, "action": action]) { _, new in new }
    let data = try await send("/vibe/features", JSONSerialization.data(withJSONObject: body))
    guard !closed, let result = try JSONSerialization.jsonObject(with: data) as? [String: Any],
          result["v"] as? Int == 1, result["did"] as? String == did
    else { throw VibeError.invalidResponse }
    return result
  }

  public struct Request: Sendable { public let id: String; public let expiresAt: Int64 }
  public enum Result: Sendable { case pending, declined, completed(Data) }

  public func request(_ feature: String, version: Int = 1) async throws -> Request {
    guard feature.range(of: #"^[a-z][a-z0-9.-]{0,62}$"#, options: .regularExpression) != nil,
          version > 0 else { throw VibeError.invalidInput }
    let data = try await call("request", ["feature": feature, "version": version])
    guard data["status"] as? String == "pending", let id = data["id"] as? String,
          let expires = data["expiresAt"] as? Int64 else { throw VibeError.invalidResponse }
    return Request(id: try ticket(id), expiresAt: expires)
  }

  public func redeem(_ id: String) async throws -> Result {
    let data = try await call("redeem", ["id": try ticket(id)])
    switch data["status"] as? String {
    case "pending": return .pending
    case "declined": return .declined
    case "completed":
      guard data["id"] as? String == id, let items = data["items"] as? [[String: Any]], !items.isEmpty
      else { throw VibeError.invalidResponse }
      return .completed(try JSONSerialization.data(withJSONObject: items))
    default: throw VibeError.invalidResponse
    }
  }

  public func deletions() async throws -> [String] {
    guard let ids = try await call("deletions")["ids"] as? [String] else { throw VibeError.invalidResponse }
    return try ids.map(ticket)
  }

  public func confirmDeletion(_ id: String) async throws {
    guard try await call("confirmDeletion", ["id": try ticket(id)])["status"] as? String == "confirmed"
    else { throw VibeError.invalidResponse }
  }
}
