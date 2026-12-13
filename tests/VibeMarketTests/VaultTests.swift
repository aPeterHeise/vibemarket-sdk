import XCTest
import VibeMarket

final class VaultTests: XCTestCase {
  func testAuthority() throws {
    let grant = try Vault.scope("music")
    func open(_ did: String) throws -> Vault {
      try Vault(did: "did:plc:a", kind: "music", access: .read, operatorName: "Example",
        purpose: "Listen", grantedScope: grant.replacingOccurrences(of: "?skey=", with: "?authority=" + did + "&skey="),
        send: { _,_ in Data() }, review: { _ in false })
    }
    XCTAssertNoThrow(try open("did:plc:a"))
    XCTAssertThrowsError(try open("did:plc:b"))
  }
  func testReview() async throws {
    XCTAssertThrowsError(try Vault.scope("friend", .publish))
    let grant = try Vault.scope("music", .publish)
    func make(_ scope: String) throws -> Vault {
      try Vault(did: "did:plc:a", kind: "music", access: .publish, operatorName: "Example",
        purpose: "Share", grantedScope: scope, send: { path, body in
          XCTAssertEqual(path, "/xrpc/com.atproto.repo.createRecord")
          return Data(#"{"uri":"example","cid":"ok"}"#.utf8)
        }, review: { $0.destination == "public" && $0.preview.contains("Example") })
    }
    XCTAssertThrowsError(try make(grant + " repo:unexpected"))
    let vault = try make(grant)
    do {
      _ = try await vault.publish(.song(artist: "X", track: "Y"))
      XCTFail("Unreviewed write")
    } catch { XCTAssertEqual(error as? VibeError, .http(403,"Declined")) }
    let receipt = try await vault.publish(.song(artist:"Example",track:"Y"))
    XCTAssertEqual(receipt.cid, "ok")
    await vault.close()
  }
}
