import Foundation

public enum Access: Sendable { case read, edit, publish }
public struct Review: Sendable {
  public let operatorName, purpose, did, destination, collection, action, preview: String
}

/// A single OAuth session with one dedicated personal Space or a public create grant.
public actor Vault {
  public typealias Reviewer = @Sendable (Review) async throws -> Bool
  private static let prefix = "de.pheise.vibemarket.vault."
  private static let policy = "com.atproto.personalspace.policy"
  private let did, kind, operatorName, purpose, collection: String
  private let send: Transport
  private let review: Reviewer
  private let access: Access
  public let space: String
  private var closed = false

  private static func collection(_ kind: String) throws -> String {
    if kind == "friend" { return "de.pheise.vibemarket.friend" }
    guard let category = Category(rawValue: kind) else { throw VibeError.invalidInput }
    return category.collection
  }

  public static func scope(_ kind: String, _ access: Access = .read) throws -> String {
    let name = try collection(kind)
    if access == .publish {
      guard kind != "friend", kind != "dating" else { throw VibeError.privateOnly }
      return "atproto repo:" + name + "?action=create"
    }
    return "atproto space:" + prefix + kind + "?skey=self&collection=" + name
      + "&action=read_self" + (access == .edit ? "&action=create&action=delete&manage=create" : "")
  }

  public init(did: String, kind: String, access: Access, operatorName: String, purpose: String,
              grantedScope: String, send: @escaping Transport, review: @escaping Reviewer) throws {
    let expected = try Self.scope(kind, access)
    let resolved = expected.replacingOccurrences(of: "?skey=", with: "?authority=" + did + "&skey=")
    let grant = grantedScope.components(separatedBy: " ").sorted()
    guard [expected, resolved].contains(where: { grant == $0.components(separatedBy: " ").sorted() }),
          !operatorName.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty,
          !purpose.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else { throw VibeError.invalidInput }
    self.did = try Client(did: did, send: send).did
    self.kind = kind
    self.access = access
    self.operatorName = operatorName
    self.purpose = purpose
    self.send = send
    self.review = review
    collection = try Self.collection(kind)
    space = "at:space/" + did + "/" + Self.prefix + kind + "/self"
  }
  public func close() { closed = true }

  private func approve(_ action: String, _ data: Data? = nil) async throws {
    guard !closed, (action == "publish") == (access == .publish),
          access != .read || action == "read" else { throw VibeError.http(403, "AccessDenied") }
    let request = Review(operatorName: operatorName, purpose: purpose, did: did,
      destination: action == "publish" ? "public" : space, collection: collection, action: action,
      preview: data.map { String(decoding: $0, as: UTF8.self) } ?? "All own records in this Space")
    guard try await review(request) else { throw VibeError.http(403, "Declined") }
  }

  private func call(_ method: String, _ body: Data? = nil, query: [String: String] = [:]) async throws -> Data {
    guard !closed else { throw VibeError.http(403, "Closed") }
    var url = URLComponents()
    url.queryItems = query.map { URLQueryItem(name: $0.key, value: $0.value) }
    let params = (url.percentEncodedQuery ?? "").replacingOccurrences(of: "+", with: "%2B")
    let data = try await send("/xrpc/com.atproto." + method + (query.isEmpty ? "" : "?" + params), body)
    guard !closed else { throw VibeError.http(403, "Closed") }
    return data
  }
  private struct Info: Decodable { let space: String; let policy: [String: String]? }
  private func verify() async throws {
    let data = try await call("space.getSpace", query: ["space": space])
    let info = try JSONDecoder().decode(Info.self, from: data)
    guard info.space == space, info.policy?["$type"] == Self.policy else { throw VibeError.unexpectedSpace }
  }
  @discardableResult public func create() async throws -> String {
    let data = try JSONSerialization.data(withJSONObject: ["spaceType": Self.prefix + kind,
        "skey": "self", "policy": ["$type": Self.policy]])
    try await approve("createSpace", data)
    let reply = try await call("space.createSpace", data)
    guard try JSONDecoder().decode(Info.self, from: reply).space == space else { throw VibeError.unexpectedSpace }
    return space
  }
  public func list(cursor: String? = nil) async throws -> Page {
    try await approve("read")
    try await verify()
    var params = ["repo": did, "space": space, "collection": collection]
    params["cursor"] = cursor
    let data = try await call("space.listRecords", query: params)
    return try JSONDecoder().decode(Page.self, from: data)
  }
  private func write(_ value: [String: Any], publish: Bool) async throws -> Receipt {
    guard value["$type"] as? String == collection else { throw VibeError.invalidInput }
    var body: [String: Any] = ["repo": did, "collection": collection, "record": value]
    if !publish { body["space"] = space }
    let data = try JSONSerialization.data(withJSONObject: body)
    try await approve(publish ? "publish" : "save", data)
    if !publish { try await verify() }
    let reply = try await call(publish ? "repo.createRecord" : "space.createRecord", data)
    return try JSONDecoder().decode(Receipt.self, from: reply)
  }
  public func save(_ activity: Activity) async throws -> Receipt {
    try await write(activity.encode(), publish: false)
  }
  public func publish(_ activity: Activity) async throws -> Receipt {
    try await write(activity.encode(), publish: true)
  }
  public func saveContact(_ subject: String) async throws -> Receipt {
    guard kind == "friend" else { throw VibeError.invalidInput }
    let contact = try Client(did: subject, send: send).did
    return try await write(["$type": collection, "subject": contact,
      "createdAt": ISO8601DateFormatter().string(from: Date())], publish: false)
  }
  public func remove(_ rkey: String) async throws {
    guard rkey.range(of: #"^[a-zA-Z0-9._~:-]{1,512}$"#, options: .regularExpression) != nil,
          rkey != ".", rkey != ".." else { throw VibeError.invalidInput }
    let data = try JSONSerialization.data(withJSONObject: ["repo": did, "space": space,
      "collection": collection, "rkey": rkey])
    try await approve("remove", data)
    try await verify()
    _ = try await call("space.deleteRecord", data)
  }
}
