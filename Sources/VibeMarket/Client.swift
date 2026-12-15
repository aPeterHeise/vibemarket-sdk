import Foundation

private let ns = "de.pheise.vibemarket."
private let personal = ns + "personal"
private let policy = "com.atproto.personalspace.policy"
private let followType = "app.bsky.graph.follow"

public enum VibeError: Error, Equatable {
  case invalidInput, privateOnly, unexpectedSpace, invalidResponse
  case http(Int, String)
}
public enum Category: String, Sendable {
  case running, dating, meetup, gaming, learning, music, secondhand, photography, football
  public var collection: String { self == .running ? "space.for-my.activity" : ns + rawValue }
}

private func label(_ value: String) throws -> String {
  let v = value.trimmingCharacters(in: .whitespacesAndNewlines)
  guard (1...300).contains(v.utf8.count) else { throw VibeError.invalidInput }
  return v
}
private func account(_ did: String) throws -> String {
  guard did.range(of: #"^did:[a-z0-9]+:[A-Za-z0-9._:%-]+$"#, options: .regularExpression) != nil
  else { throw VibeError.invalidInput }
  return did
}
private func timestamp(_ date: Date = Date()) -> String {
  ISO8601DateFormatter().string(from: date)
}
private func record(_ type: String, _ fields: [String: Any]) -> [String: Any] {
  fields.merging(["$type": type, "createdAt": timestamp()]) { _, new in new }
}
public enum Activity: Sendable {
  case run(meters: Int, seconds: Int, day: String)
  case dateProfile(introduction: String, interest: String)
  case meetup(title: String, startsAt: Date)
  case game(game: String, mode: String)
  case lesson(topic: String, minutes: Int)
  case song(artist: String, track: String)

  case listing(item: String, condition: String, euroCents: Int)
  case photoChallenge(theme: String, prompt: String)
  case teamFollow(team: String, competition: String)

  public func encode() throws -> [String: Any] {
    switch self {
    case .run(let meters, let seconds, let day):
      let start = day + "T12:00:00Z"
      guard meters > 0, seconds > 0, let d = ISO8601DateFormatter().date(from: start),
        timestamp(d) == start
      else { throw VibeError.invalidInput }
      return record(
        Category.running.collection,
        [
          "sport": "run", "distance": String(meters), "movingTime": seconds, "startedAt": start,
          "startedAtPrecision": "day",
        ])
    case .dateProfile(let intro, let interest):
      return try record(
        Category.dating.collection, ["introduction": label(intro), "interest": label(interest)])
    case .meetup(let title, let date):
      return try record(
        Category.meetup.collection, ["title": label(title), "startsAt": timestamp(date)])
    case .game(let game, let mode):
      return try record(Category.gaming.collection, ["game": label(game), "mode": label(mode)])
    case .lesson(let topic, let minutes):
      guard minutes > 0 else { throw VibeError.invalidInput }
      return try record(Category.learning.collection, ["topic": label(topic), "minutes": minutes])
    case .listing(let item, let condition, let euroCents):
      guard (0...Int(Int32.max)).contains(euroCents) else { throw VibeError.invalidInput }
      return try record(
        Category.secondhand.collection,
        ["item": label(item), "condition": label(condition), "euroCents": euroCents])
    case .photoChallenge(let theme, let prompt):
      return try record(Category.photography.collection, ["theme": label(theme), "prompt": label(prompt)])
    case .teamFollow(let team, let competition):
      return try record(Category.football.collection, ["team": label(team), "competition": label(competition)])
    case .song(let artist, let track):
      return try record(
        Category.music.collection, ["artist": label(artist), "track": label(track)])
    }
  }
}

public struct Receipt: Decodable, Sendable {
  public let uri: String
  public let cid: String
}
public struct Page: Decodable, Sendable {
  public let records: [Row]
  public let cursor: String?
}
public struct Row: Decodable, Sendable {
  public let uri: String?
  public let rkey: String?
  public let cid: String
  public let value: Fields
}
public struct Fields: Decodable, Sendable {
  public let name, category, community, subject, createdAt: String?
  public let sport, distance, startedAt, startedAtPrecision: String?
  public let movingTime, minutes, euroCents: Int?
  public let item, condition, theme, prompt, team, competition: String?
  public let title, startsAt, introduction, interest, artist, track, topic, game, mode: String?
}
private struct Space: Decodable {
  let space: String
  let policy: [String: String]?
}
private struct Session: Decodable {
  let did, accessJwt: String
}

private final class NoRedirect: NSObject, URLSessionTaskDelegate {
  func urlSession(
    _ session: URLSession, task: URLSessionTask,
    willPerformHTTPRedirection response: HTTPURLResponse,
    newRequest request: URLRequest, completionHandler: @escaping (URLRequest?) -> Void
  ) {
    completionHandler(nil)
  }
}

/// A signed PDS request. Body is nil for GET, JSON for POST. Throw for non-2xx responses.
public typealias Transport = @Sendable (_ path: String, _ body: Data?) async throws -> Data
public struct Client: Sendable {
  public let did: String
  private let send: Transport
  public init(did: String, send: @escaping Transport) throws {
    self.did = try account(did)
    self.send = send
  }
  private static func http(_ origin: String, token: String? = nil) -> Transport {
    return { path, body in
      guard let url = URL(string: origin + path) else { throw VibeError.invalidInput }
      var req = URLRequest(
        url: url, cachePolicy: .reloadIgnoringLocalCacheData, timeoutInterval: 25)
      req.httpMethod = body == nil ? "GET" : "POST"
      req.httpBody = body
      if body != nil { req.setValue("application/json", forHTTPHeaderField: "Content-Type") }
      if let token { req.setValue("Bearer " + token, forHTTPHeaderField: "Authorization") }
      let (data, response) = try await URLSession.shared.data(for: req, delegate: NoRedirect())
      guard let res = response as? HTTPURLResponse else { throw VibeError.invalidResponse }
      guard (200...299).contains(res.statusCode) else {
        let error = try? JSONSerialization.jsonObject(with: data) as? [String: Any]
        throw VibeError.http(res.statusCode, error?["error"] as? String ?? "RequestFailed")
      }
      return data
    }
  }

  /// Development on a trusted HTTPS PDS. App passwords cannot access private Spaces.
  public static func login(pds: String, identifier: String, appPassword: String) async throws
    -> Client
  {
    guard let url = URLComponents(string: pds), url.scheme == "https", url.host?.isEmpty == false,
      url.user == nil, url.password == nil, url.fragment == nil, url.query == nil,
      ["", "/"].contains(url.path)
    else { throw VibeError.invalidInput }
    let origin = pds.hasSuffix("/") ? String(pds.dropLast()) : pds
    let body = try JSONEncoder().encode(["identifier": identifier, "password": appPassword])
    let data = try await http(origin)("/xrpc/com.atproto.server.createSession", body)
    let session = try JSONDecoder().decode(Session.self, from: data)
    return try Client(did: session.did, send: http(origin, token: session.accessJwt))
  }

  private func get<T: Decodable>(_ method: String, _ query: [String: String]) async throws -> T {
    var url = URLComponents()
    url.queryItems = query.map { URLQueryItem(name: $0.key, value: $0.value) }
    let params = (url.percentEncodedQuery ?? "").replacingOccurrences(of: "+", with: "%2B")
    let data = try await send("/xrpc/com.atproto." + method + "?" + params, nil)
    return try JSONDecoder().decode(T.self, from: data)
  }
  private func post(_ method: String, _ data: [String: Any]) async throws -> Data {
    try await send("/xrpc/com.atproto." + method, JSONSerialization.data(withJSONObject: data))
  }

  public var privateSpace: String { "at:space/" + did + "/" + personal + "/self" }
  @discardableResult public func createPrivateSpace() async throws -> String {
    let data = try await post(
      "space.createSpace", ["spaceType": personal, "skey": "self", "policy": ["$type": policy]])
    guard try JSONDecoder().decode(Space.self, from: data).space == privateSpace else {
      throw VibeError.unexpectedSpace
    }
    return privateSpace
  }
  private func target(_ isPrivate: Bool) async throws -> [String: String] {
    if !isPrivate { return ["repo": did] }
    let info: Space = try await get("space.getSpace", ["space": privateSpace])
    guard info.space == privateSpace, info.policy?["$type"] == policy else {
      throw VibeError.unexpectedSpace
    }
    return ["space": privateSpace, "repo": did]
  }
  private func create(_ value: [String: Any], _ isPrivate: Bool = false) async throws -> Receipt {
    var params: [String: Any] = try await target(isPrivate)
    params["collection"] = value["$type"]
    params["record"] = value
    let data = try await post(isPrivate ? "space.createRecord" : "repo.createRecord", params)
    return try JSONDecoder().decode(Receipt.self, from: data)
  }
  private func list(_ type: String, _ cursor: String?, _ isPrivate: Bool = false) async throws
    -> Page
  {
    var params = try await target(isPrivate)
    params["collection"] = type
    params["cursor"] = cursor
    return try await get(isPrivate ? "space.listRecords" : "repo.listRecords", params)
  }
  private func delete(_ type: String, _ key: String, _ isPrivate: Bool = false) async throws {
    guard key.range(of: #"^[a-zA-Z0-9._~:-]{1,512}$"#, options: .regularExpression) != nil,
      key != ".", key != ".."
    else { throw VibeError.invalidInput }
    var params = try await target(isPrivate)
    params["collection"] = type
    params["rkey"] = key
    _ = try await post(isPrivate ? "space.deleteRecord" : "repo.deleteRecord", params)
  }
  public func publishSpace(_ name: String, category: Category) async throws -> Receipt {
    try await create(
      record(ns + "community", ["name": label(name), "category": category.rawValue]))
  }
  public func join(_ community: String) async throws -> Receipt {
    guard
      community.range(
        of: #"^at://did:[a-zA-Z0-9._:%-]+/de[.]pheise[.]vibemarket[.]community/[a-zA-Z0-9._~:-]+$"#,
        options: .regularExpression) != nil
    else { throw VibeError.invalidInput }
    return try await create(record(ns + "membership", ["community": community]))
  }
  public func leave(_ key: String) async throws { try await delete(ns + "membership", key) }
  public func spaces(cursor: String? = nil) async throws -> Page {
    try await list(ns + "community", cursor)
  }
  public func memberships(cursor: String? = nil) async throws -> Page {
    try await list(ns + "membership", cursor)
  }
  public func follow(_ subject: String) async throws -> Receipt {
    try await create(record(followType, ["subject": account(subject)]))
  }
  public func follows(cursor: String? = nil) async throws -> Page {
    try await list(followType, cursor)
  }
  public func unfollow(_ key: String) async throws { try await delete(followType, key) }
  public func addFriend(_ subject: String) async throws -> Receipt {
    try await create(record(ns + "friend", ["subject": account(subject)]), true)
  }
  public func friends(cursor: String? = nil) async throws -> Page {
    try await list(ns + "friend", cursor, true)
  }
  public func removeFriend(_ key: String) async throws {
    try await delete(ns + "friend", key, true)
  }
  public func save(_ activity: Activity) async throws -> Receipt {
    try await create(activity.encode(), true)
  }
  public func publish(_ activity: Activity) async throws -> Receipt {
    if case .dateProfile = activity { throw VibeError.privateOnly }
    return try await create(activity.encode())
  }
  public func activities(_ category: Category, cursor: String? = nil) async throws -> Page {
    try await list(category.collection, cursor, true)
  }
  public func published(_ category: Category, cursor: String? = nil) async throws -> Page {
    try await list(category.collection, cursor)
  }
}

public enum Providers {
  public static let eurosky = "https://eurosky.social"
  public static let vibe = "https://id.vibemarket.pheise.de"
  public static let bluesky = "https://bsky.social"
  public static let grain = "https://groups.grain.social"
  public static let atmosynth = "https://groups.atmosynth.at"
  @available(*, deprecated, message: "Grants the entire mixed library. Use Vault.scope.")
  public static let privateScope =
    "space:de.pheise.vibemarket.personal?manage=create&collection=space.for-my.activity&collection=de.pheise.vibemarket.friend&collection=de.pheise.vibemarket.dating&collection=de.pheise.vibemarket.meetup&collection=de.pheise.vibemarket.music&collection=de.pheise.vibemarket.gaming&collection=de.pheise.vibemarket.learning&collection=de.pheise.vibemarket.secondhand&collection=de.pheise.vibemarket.photography&collection=de.pheise.vibemarket.football"
  public static let groupScope =
    "atproto repo:org.atgrp.declaration space:de.pheise.vibemarket.board?manage=create&action=read"
}

extension Client {
  /// Provide your OAuth coordinator. It must return a session signed for the group DID.
  public static func createGroup(
    host: String,
    authorize: (_ issuer: String, _ scope: String, _ prompt: String) async throws -> Client
  ) async throws -> Client {
    try await createAccount(host: host, scope: Providers.groupScope, authorize: authorize)
  }
  public static func createAccount(
    host: String, scope: String = "atproto",
    authorize: (_ issuer: String, _ scope: String, _ prompt: String) async throws -> Client
  ) async throws -> Client {
    guard let url = URLComponents(string: host), url.scheme == "https", url.host?.isEmpty == false,
      url.user == nil, url.password == nil, url.fragment == nil, url.query == nil,
      ["", "/"].contains(url.path)
    else { throw VibeError.invalidInput }
    return try await authorize(host, scope, "create")
  }
  public func declareGroup() async throws -> Receipt {
    let collection = "org.atgrp.declaration"
    let data = try await post(
      "repo.putRecord",
      ["repo": did, "collection": collection, "rkey": "self", "record": ["$type": collection]])
    return try JSONDecoder().decode(Receipt.self, from: data)
  }
  public func createPublicBoard() async throws -> String {
    let grants: [[String: Any]] = ["admin", "member"].map {
      ["role": $0, "read": true, "write": true]
    }
    let policy: [String: Any] = ["$type": "org.atgrp.policy", "publicRead": true, "grants": grants]
    let data = try await post(
      "space.createSpace", ["spaceType": ns + "board", "skey": "self", "policy": policy])
    return try JSONDecoder().decode(Space.self, from: data).space
  }
  public func publishToBoard(_ group: String, activity: Activity) async throws -> Receipt {
    if case .dateProfile = activity { throw VibeError.privateOnly }
    let value = try activity.encode()
    let space = try "at:space/" + account(group) + "/" + ns + "board/self"
    let data = try await post(
      "space.createRecord",
      ["repo": did, "space": space, "collection": value["$type"] as Any, "record": value])
    return try JSONDecoder().decode(Receipt.self, from: data)
  }
}

public struct Actor: Decodable, Sendable {
  public let did, handle: String
  public let displayName, avatar, description: String?
}
public struct SearchPage: Decodable, Sendable {
  public let actors: [Actor]
  public let cursor: String?
}
public struct Recovery: Sendable {
  public let status: String
  public let count: Int
}
public struct Portability: Sendable {
  public let did: String
  public let friends, memberships, activities: Recovery
}
extension Client {
  private func directory<T: Decodable>(
    _ index: String, _ method: String, _ params: [String: String]
  ) async throws -> T {
    guard let url = URLComponents(string: index), url.scheme == "https", url.host?.isEmpty == false,
      url.user == nil, url.password == nil, url.fragment == nil, url.query == nil,
      ["", "/"].contains(url.path)
    else { throw VibeError.invalidInput }
    var parts = URLComponents()
    parts.queryItems = params.map { URLQueryItem(name: $0.key, value: $0.value) }
    let query = (parts.percentEncodedQuery ?? "").replacingOccurrences(of: "+", with: "%2B")
    let data = try await Self.http(index.hasSuffix("/") ? String(index.dropLast()) : index)(
      "/xrpc/" + method + "?" + query, nil)
    return try JSONDecoder().decode(T.self, from: data)
  }
  public func searchPeople(
    _ query: String, cursor: String? = nil, index: String = "https://public.api.bsky.app"
  ) async throws -> SearchPage {
    var params = ["q": try label(query), "limit": "25"]
    params["cursor"] = cursor
    let page: SearchPage = try await directory(index, "app.bsky.actor.searchActors", params)
    for actor in page.actors { _ = try account(actor.did) }
    return page
  }
  public func resolveHandle(_ handle: String, index: String = "https://public.api.bsky.app")
    async throws -> String
  {
    var clean = try label(handle).lowercased()
    if clean.first == "@" { clean.removeFirst() }
    guard clean.range(of: "^([a-z0-9-]+[.])+[a-z][a-z0-9-]*$", options: .regularExpression) != nil
    else { throw VibeError.invalidInput }
    struct Identity: Decodable { let did: String }
    let result: Identity = try await directory(
      index, "com.atproto.identity.resolveHandle", ["handle": clean])
    return try account(result.did)
  }
  private func scan(_ read: (String?) async throws -> Page, match: ((Row) -> Bool)? = nil)
    async throws -> (Row?, Recovery)
  {
    var cursor: String?
    var count = 0
    var seen = Set<String>()
    for _ in 0..<100 {
      let page = try await read(cursor)
      count += page.records.count
      if let match, let found = page.records.first(where: match) {
        return (found, Recovery(status: "ok", count: count))
      }
      guard let next = page.cursor, !next.isEmpty else {
        return (nil, Recovery(status: "ok", count: count))
      }
      if !seen.insert(next).inserted { break }
      cursor = next
    }
    if match != nil { throw VibeError.invalidResponse }
    return (nil, Recovery(status: "partial", count: count))
  }
  public func findFriend(_ subject: String) async throws -> Row? {
    _ = try account(subject)
    return try await scan(friends(cursor:)) { $0.value.subject == subject }.0
  }
  public func findMembership(_ uri: String) async throws -> Row? {
    try await scan(memberships(cursor:)) { $0.value.community == uri }.0
  }
  public func addFriendOnce(_ subject: String) async throws -> Receipt? {
    guard subject != did else { throw VibeError.invalidInput }
    if try await findFriend(subject) != nil { return nil }
    return try await addFriend(subject)
  }
  public func joinOnce(_ uri: String) async throws -> Receipt? {
    if try await findMembership(uri) != nil { return nil }
    return try await join(uri)
  }
  private func report(_ read: (String?) async throws -> Page) async throws -> Recovery {
    do { return try await scan(read).1 } catch VibeError.http(let status, _)
      where [401, 403].contains(status)
    { return Recovery(status: "denied", count: 0) } catch {
      try Task.checkCancellation()
      return Recovery(status: "unavailable", count: 0)
    }
  }
  public func portability(_ category: Category) async throws -> Portability {
    try await Portability(
      did: did, friends: report(friends(cursor:)), memberships: report(memberships(cursor:)),
      activities: report { try await activities(category, cursor: $0) })
  }
}
