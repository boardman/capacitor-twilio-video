// swift-tools-version: 5.9
import PackageDescription

let package = Package(
    name: "CapacitorTwilioVideo",
    platforms: [.iOS(.v15)],
    products: [
        .library(
            name: "CapacitorTwilioVideo",
            targets: ["TwilioVideoPlugin"])
    ],
    dependencies: [
        .package(url: "https://github.com/ionic-team/capacitor-swift-pm.git", from: "8.0.0"),
        .package(url: "https://github.com/twilio/twilio-video-ios.git", from: "5.8.0")
    ],
    targets: [
        .target(
            name: "TwilioVideoPlugin",
            dependencies: [
                .product(name: "Capacitor", package: "capacitor-swift-pm"),
                .product(name: "Cordova", package: "capacitor-swift-pm"),
                .product(name: "TwilioVideo", package: "twilio-video-ios")
            ],
            path: "ios/Sources/TwilioVideoPlugin",
            linkerSettings: [
                .linkedFramework("AudioToolbox"),
                .linkedFramework("VideoToolbox"),
                .linkedFramework("AVFoundation"),
                .linkedFramework("CoreTelephony"),
                .linkedFramework("GLKit"),
                .linkedFramework("CoreMedia")
            ])
    ]
)
