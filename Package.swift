// swift-tools-version: 5.9
import PackageDescription

let package = Package(
    name: "VibeMarket",
    platforms: [.iOS(.v15), .macOS(.v12)],
    products: [.library(name: "VibeMarket", targets: ["VibeMarket"])],
    targets: [.target(name: "VibeMarket"), .testTarget(name: "VibeMarketTests", dependencies: ["VibeMarket"], path: "tests/VibeMarketTests")]
)
