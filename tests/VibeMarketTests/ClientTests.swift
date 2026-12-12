import XCTest

@testable import VibeMarket

final class ClientTests: XCTestCase {
  func testPersonalRun() async throws {
    let sdk = try Client(did: "did:plc:abc") { path, body in
      if path.contains("getSpace") {
        return Data(
          #"{"space":"at:space/did:plc:abc/de.pheise.vibemarket.personal/self","policy":{"$type":"com.atproto.personalspace.policy"}}"#
            .utf8)
      }
      XCTAssertTrue(path.hasSuffix("space.createRecord"))
      let obj = try JSONSerialization.jsonObject(with: XCTUnwrap(body)) as? [String: Any]
      let record = obj?["record"] as? [String: Any]
      XCTAssertEqual(record?["distance"] as? String, "5000")
      return Data(#"{"uri":"at:example","cid":"example"}"#.utf8)
    }
    _ = try await sdk.save(.run(meters: 5000, seconds: 1500, day: "2026-06-30"))
    do {
      _ = try await sdk.publish(.dateProfile(introduction: "Hello", interest: "music"))
      XCTFail()
    } catch VibeError.privateOnly {}
  }
  func testValidation() throws {
    XCTAssertThrowsError(try Activity.run(meters: 0, seconds: 60, day: "2026-06-30").encode())
    XCTAssertThrowsError(try Activity.run(meters: 1, seconds: 60, day: "2026-02-31").encode())
  }
}
