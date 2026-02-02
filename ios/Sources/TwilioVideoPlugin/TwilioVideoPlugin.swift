import Foundation
import Capacitor
import TwilioVideo

@objc(CapacitorTwilioVideo)
public class TwilioVideoPlugin: CAPPlugin, CAPBridgedPlugin {
    public let identifier = "CapacitorTwilioVideo"
    public let jsName = "CapacitorTwilioVideo"
    public let pluginMethods: [CAPPluginMethod] = [
        CAPPluginMethod(name: "openRoom", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "closeRoom", returnType: CAPPluginReturnPromise)
    ]

    private var videoViewController: TwilioVideoViewController?

    @objc func openRoom(_ call: CAPPluginCall) {
        guard let token = call.getString("token"),
              let roomName = call.getString("roomName") else {
            call.reject("Missing required parameters: token and roomName")
            return
        }

        DispatchQueue.main.async { [weak self] in
            guard let self = self else { return }

            let vc = TwilioVideoViewController()
            vc.token = token
            vc.roomName = roomName
            vc.modalPresentationStyle = .fullScreen

            vc.onEvent = { [weak self] eventName, data in
                var result: [String: Any] = ["event": eventName]
                if let data = data {
                    result["data"] = data
                }
                self?.notifyListeners("roomEvent", data: result)
            }

            self.videoViewController = vc

            if let rootVC = self.bridge?.viewController {
                rootVC.present(vc, animated: true) {
                    call.resolve()
                }
            } else {
                call.reject("Unable to present video view controller")
            }
        }
    }

    @objc func closeRoom(_ call: CAPPluginCall) {
        DispatchQueue.main.async { [weak self] in
            guard let self = self else {
                call.resolve()
                return
            }

            if let vc = self.videoViewController {
                vc.disconnect {
                    DispatchQueue.main.async {
                        vc.dismiss(animated: true) {
                            self.videoViewController = nil
                            call.resolve()
                        }
                    }
                }
            } else {
                call.resolve()
            }
        }
    }
}
