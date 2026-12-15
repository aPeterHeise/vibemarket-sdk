import XCTest
import VibeMarket

final class FeatureTests: XCTestCase {
  func testManaged() async throws {
    let id = String(repeating: "a", count: 43)
    let client = try FeatureClient(did: "did:plc:a", grantedScope: "atproto") { path, body in
      XCTAssertEqual(path, "/vibe/features")
      let input = try JSONSerialization.jsonObject(with: body!) as! [String: Any]
      let status = input["action"] as? String == "request" ? "pending" : "declined"
      return try JSONSerialization.data(withJSONObject: [
        "v": 1, "did": "did:plc:a", "expiresAt": 123, "id": id, "status": status
      ])
    }
    let request = try await client.request("runs.import")
    XCTAssertEqual(request.id, id)
    guard case .declined = try await client.redeem(id) else { return XCTFail("Expected decline") }
    await client.close()
  }
}
