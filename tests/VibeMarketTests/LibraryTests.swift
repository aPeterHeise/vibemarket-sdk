import XCTest
@testable import VibeMarket

final class LibraryTests: XCTestCase {
  func testLibrary() async throws {
    let sdk = try Client(did: "did:plc:test") { path, body in
      XCTAssertNil(body)
      if path.contains("getSpace") {
        return Data(#"{"space":"at:space/did:plc:test/de.pheise.vibemarket.personal/self","policy":{"$type":"com.atproto.personalspace.policy"}}"#.utf8)
      }
      if path.contains("membership") { return Data(#"{"records":[]}"#.utf8) }
      if path.contains("friend") { throw VibeError.http(403, "Forbidden") }
      if path.contains("cursor=") {
        XCTAssertTrue(path.contains("cursor=a%2Bb%26"))
        return Data(#"{"records":[{"cid":"c","rkey":"a","value":{"distance":"5000"}},{"cid":"c","rkey":"b","value":{"distance":"5000"}}],"cursor":"a+b&"}"#.utf8)
      }
      return Data(#"{"records":[{"cid":"c","rkey":"a","value":{"distance":"5000"}}],"cursor":"a+b&"}"#.utf8)
    }
    let library = try await sdk.openLibrary(.running)
    XCTAssertEqual(library.did, sdk.did)
    XCTAssertEqual(library.memberships.status, .ok)
    XCTAssertEqual(library.friends.status, .denied)
    XCTAssertTrue(library.activities.hasMore)
    let second = try await library.activities.next()
    XCTAssertEqual(second?.status, .partial)
    XCTAssertEqual(second?.records.count, 1)
    XCTAssertEqual(second?.records.first?.rkey, "b")
    XCTAssertEqual(second?.hasMore, false)
  }

  func testMissingSpace() async throws {
    let sdk = try Client(did: "did:plc:test") { path, _ in
      if path.contains("getSpace") { throw VibeError.http(400, "SpaceNotFound") }
      throw VibeError.http(404, "UnknownMethod")
    }
    let library = try await sdk.openLibrary(.football)
    XCTAssertEqual(library.memberships.status, .unavailable)
    XCTAssertEqual(library.activities.status, .missingSpace)
  }
}
