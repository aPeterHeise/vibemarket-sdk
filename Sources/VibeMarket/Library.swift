import Foundation

public enum LibraryStatus: String, Sendable {
  case ok, partial, denied, missingSpace, unavailable
}

public struct LibraryPage: Sendable {
  public let status: LibraryStatus
  public let records: [Row]
  private let continuation: (@Sendable () async throws -> LibraryPage)?

  fileprivate init(_ status: LibraryStatus, _ records: [Row] = [],
                   next: (@Sendable () async throws -> LibraryPage)? = nil) {
    self.status = status
    self.records = records
    self.continuation = next
  }

  public var hasMore: Bool { continuation != nil }
  public func next() async throws -> LibraryPage? { try await continuation?() }
}

public struct PersonalLibrary: Sendable {
  public let did: String
  public let memberships, friends, activities: LibraryPage
}

extension Client {
  @available(*, deprecated, message: "Use dedicated Vaults and request memberships separately.")
  public func openLibrary(_ category: Category) async throws -> PersonalLibrary {
    let clubs = try await libraryPage({ try await self.memberships(cursor: $0) }, .membership)
    let contacts = try await libraryPage({ try await self.friends(cursor: $0) }, .friend)
    let items = try await libraryPage({ try await self.activities(category, cursor: $0) }, .activity)
    return PersonalLibrary(did: did, memberships: clubs, friends: contacts, activities: items)
  }
}

private enum ListKind: Sendable { case membership, friend, activity }

private func libraryPage(
  _ read: @escaping @Sendable (String?) async throws -> Page, _ kind: ListKind,
  cursor: String? = nil, cursors: Set<String> = [], identities: Set<String> = []
) async throws -> LibraryPage {
  try Task.checkCancellation()
  let page: Page
  do {
    page = try await read(cursor)
  } catch {
    try Task.checkCancellation()
    if error is CancellationError { throw error }
    if case VibeError.http(let status, let code) = error {
      if status == 401 || status == 403 { return LibraryPage(.denied) }
      if kind != .membership && code == "SpaceNotFound" { return LibraryPage(.missingSpace) }
    }
    return LibraryPage(.unavailable)
  }
  try Task.checkCancellation()
  var seen = identities
  var records: [Row] = []
  var partial = false
  for row in page.records {
    let id: String?
    switch kind {
    case .membership: id = row.value.community
    case .friend: id = row.value.subject
    case .activity: id = row.rkey ?? row.uri?.components(separatedBy: "/").last
    }
    guard let id, !id.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else {
      partial = true
      continue
    }
    if seen.insert(id).inserted { records.append(row) }
  }
  if partial { return LibraryPage(.partial, records) }
  guard let next = page.cursor, !next.isEmpty else { return LibraryPage(.ok, records) }
  if cursors.contains(next) { return LibraryPage(.partial, records) }
  return LibraryPage(.ok, records) { [seen] in
    try await libraryPage(read, kind, cursor: next, cursors: cursors.union([next]), identities: seen)
  }
}
