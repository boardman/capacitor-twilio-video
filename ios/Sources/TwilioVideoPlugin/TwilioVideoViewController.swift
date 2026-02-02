import UIKit
import TwilioVideo
import AVFoundation

class TwilioVideoViewController: UIViewController {

    // MARK: - Public properties
    var token: String = ""
    var roomName: String = ""
    var onEvent: ((String, [String: Any]?) -> Void)?

    // MARK: - Twilio Video
    private var room: Room?
    private var localAudioTrack: LocalAudioTrack?
    private var localVideoTrack: LocalVideoTrack?
    private var cameraSource: CameraSource?
    private var remoteParticipant: RemoteParticipant?

    // MARK: - UI Elements
    private let remoteVideoView = VideoView()
    private let localVideoView = VideoView()
    private let hangUpButton = UIButton(type: .system)
    private let muteButton = UIButton(type: .system)
    private let switchCameraButton = UIButton(type: .system)
    private let videoToggleButton = UIButton(type: .system)
    private let toolbarView = UIView()

    private var isMuted = false
    private var isVideoEnabled = true
    private var disconnectCompletion: (() -> Void)?
    private var disconnectTimer: Timer?

    // MARK: - Lifecycle

    override func viewDidLoad() {
        super.viewDidLoad()
        view.backgroundColor = .black
        setupUI()
        checkPermissionsAndConnect()
    }

    override func viewDidLayoutSubviews() {
        super.viewDidLayoutSubviews()
        remoteVideoView.frame = view.bounds
    }

    override var prefersStatusBarHidden: Bool { true }

    // MARK: - UI Setup

    private func setupUI() {
        // Remote video - full screen
        remoteVideoView.frame = view.bounds
        remoteVideoView.contentMode = .scaleAspectFill
        view.addSubview(remoteVideoView)

        // Local video - small thumbnail in corner
        let localSize: CGFloat = 120
        localVideoView.frame = CGRect(
            x: view.bounds.width - localSize - 16,
            y: view.safeAreaInsets.top + 16,
            width: localSize,
            height: localSize * 4 / 3
        )
        localVideoView.layer.cornerRadius = 8
        localVideoView.clipsToBounds = true
        localVideoView.contentMode = .scaleAspectFill
        localVideoView.autoresizingMask = [.flexibleLeftMargin, .flexibleBottomMargin]
        view.addSubview(localVideoView)

        // Toolbar background
        let toolbarHeight: CGFloat = 100
        toolbarView.frame = CGRect(
            x: 0,
            y: view.bounds.height - toolbarHeight,
            width: view.bounds.width,
            height: toolbarHeight
        )
        toolbarView.backgroundColor = UIColor.black.withAlphaComponent(0.5)
        toolbarView.autoresizingMask = [.flexibleWidth, .flexibleTopMargin]
        view.addSubview(toolbarView)

        let buttonSize: CGFloat = 56
        let spacing: CGFloat = 24
        let totalWidth = buttonSize * 4 + spacing * 3
        let startX = (view.bounds.width - totalWidth) / 2
        let buttonY: CGFloat = 12

        // Mute button
        configureButton(muteButton, systemName: "mic.fill",
                       backgroundColor: UIColor.white.withAlphaComponent(0.3),
                       frame: CGRect(x: startX, y: buttonY, width: buttonSize, height: buttonSize))
        muteButton.addTarget(self, action: #selector(toggleMute), for: .touchUpInside)
        toolbarView.addSubview(muteButton)

        // Video toggle button
        configureButton(videoToggleButton, systemName: "video.fill",
                       backgroundColor: UIColor.white.withAlphaComponent(0.3),
                       frame: CGRect(x: startX + buttonSize + spacing, y: buttonY, width: buttonSize, height: buttonSize))
        videoToggleButton.addTarget(self, action: #selector(toggleVideo), for: .touchUpInside)
        toolbarView.addSubview(videoToggleButton)

        // Switch camera button
        configureButton(switchCameraButton, systemName: "camera.rotate.fill",
                       backgroundColor: UIColor.white.withAlphaComponent(0.3),
                       frame: CGRect(x: startX + (buttonSize + spacing) * 2, y: buttonY, width: buttonSize, height: buttonSize))
        switchCameraButton.addTarget(self, action: #selector(switchCamera), for: .touchUpInside)
        toolbarView.addSubview(switchCameraButton)

        // Hang up button
        configureButton(hangUpButton, systemName: "phone.down.fill",
                       backgroundColor: .systemRed,
                       frame: CGRect(x: startX + (buttonSize + spacing) * 3, y: buttonY, width: buttonSize, height: buttonSize))
        hangUpButton.addTarget(self, action: #selector(hangUp), for: .touchUpInside)
        toolbarView.addSubview(hangUpButton)
    }

    private func configureButton(_ button: UIButton, systemName: String, backgroundColor: UIColor, frame: CGRect) {
        button.frame = frame
        button.layer.cornerRadius = frame.width / 2
        button.backgroundColor = backgroundColor
        button.tintColor = .white
        let config = UIImage.SymbolConfiguration(pointSize: 22, weight: .medium)
        button.setImage(UIImage(systemName: systemName, withConfiguration: config), for: .normal)
    }

    // MARK: - Position local video after safe area is known

    override func viewSafeAreaInsetsDidChange() {
        super.viewSafeAreaInsetsDidChange()
        let localSize: CGFloat = 120
        localVideoView.frame = CGRect(
            x: view.bounds.width - localSize - 16,
            y: view.safeAreaInsets.top + 16,
            width: localSize,
            height: localSize * 4 / 3
        )
    }

    // MARK: - Permissions & Connect

    private func checkPermissionsAndConnect() {
        let videoStatus = AVCaptureDevice.authorizationStatus(for: .video)
        let audioStatus = AVCaptureDevice.authorizationStatus(for: .audio)

        if videoStatus == .authorized && audioStatus == .authorized {
            startLocalMediaAndConnect()
            return
        }

        if videoStatus == .denied || audioStatus == .denied {
            onEvent?("PERMISSIONS_REQUIRED", nil)
            return
        }

        // Request permissions
        AVCaptureDevice.requestAccess(for: .video) { [weak self] videoGranted in
            guard videoGranted else {
                self?.onEvent?("PERMISSIONS_REQUIRED", nil)
                return
            }
            AVCaptureDevice.requestAccess(for: .audio) { [weak self] audioGranted in
                guard audioGranted else {
                    self?.onEvent?("PERMISSIONS_REQUIRED", nil)
                    return
                }
                DispatchQueue.main.async {
                    self?.startLocalMediaAndConnect()
                }
            }
        }
    }

    private func startLocalMediaAndConnect() {
        // Create local audio track
        localAudioTrack = LocalAudioTrack(options: nil, enabled: true, name: "microphone")

        // Create camera source and local video track
        guard let frontCamera = CameraSource.captureDevice(position: .front) else {
            connect()
            return
        }

        let cameraOptions = CameraSourceOptions { _ in }
        guard let cameraSource = CameraSource(options: cameraOptions, delegate: self) else {
            connect()
            return
        }
        self.cameraSource = cameraSource
        localVideoTrack = LocalVideoTrack(source: cameraSource, enabled: true, name: "camera")
        localVideoTrack?.addRenderer(localVideoView)

        cameraSource.startCapture(device: frontCamera) { [weak self] (captureDevice: AVCaptureDevice, videoFormat: VideoFormat, error: Error?) in
            if let error = error {
                print("CapacitorTwilioVideo: Camera capture error: \(error.localizedDescription)")
            }
            DispatchQueue.main.async {
                self?.connect()
            }
        }
    }

    private func connect() {
        let options = ConnectOptions(token: token) { builder in
            builder.roomName = self.roomName

            if let audioTrack = self.localAudioTrack {
                builder.audioTracks = [audioTrack]
            }
            if let videoTrack = self.localVideoTrack {
                builder.videoTracks = [videoTrack]
            }
        }

        room = TwilioVideoSDK.connect(options: options, delegate: self)
        onEvent?("OPENED", nil)
    }

    // MARK: - Actions

    @objc private func hangUp() {
        onEvent?("HANG_UP", nil)
    }

    @objc private func toggleMute() {
        isMuted.toggle()
        localAudioTrack?.isEnabled = !isMuted

        let iconName = isMuted ? "mic.slash.fill" : "mic.fill"
        let config = UIImage.SymbolConfiguration(pointSize: 22, weight: .medium)
        muteButton.setImage(UIImage(systemName: iconName, withConfiguration: config), for: .normal)
        muteButton.backgroundColor = isMuted ? .systemRed : UIColor.white.withAlphaComponent(0.3)
    }

    @objc private func toggleVideo() {
        isVideoEnabled.toggle()
        localVideoTrack?.isEnabled = isVideoEnabled

        let iconName = isVideoEnabled ? "video.fill" : "video.slash.fill"
        let config = UIImage.SymbolConfiguration(pointSize: 22, weight: .medium)
        videoToggleButton.setImage(UIImage(systemName: iconName, withConfiguration: config), for: .normal)
        videoToggleButton.backgroundColor = isVideoEnabled ? UIColor.white.withAlphaComponent(0.3) : .systemRed
    }

    @objc private func switchCamera() {
        guard let cameraSource = cameraSource else { return }

        let currentPosition = cameraSource.device?.position ?? .front
        let newPosition: AVCaptureDevice.Position = currentPosition == .front ? .back : .front

        if let newDevice = CameraSource.captureDevice(position: newPosition) {
            cameraSource.selectCaptureDevice(newDevice) { _, _, error in
                if let error = error {
                    print("CapacitorTwilioVideo: Camera switch error: \(error.localizedDescription)")
                }
            }
        }
    }

    // MARK: - Cleanup

    func disconnect(completion: (() -> Void)? = nil) {
        guard let activeRoom = room else {
            cleanupLocalMedia()
            completion?()
            return
        }

        disconnectCompletion = completion
        activeRoom.disconnect()

        // Safety timeout: if roomDidDisconnect doesn't fire within 3 seconds,
        // force cleanup so the UI isn't stuck
        disconnectTimer = Timer.scheduledTimer(withTimeInterval: 3.0, repeats: false) { [weak self] _ in
            guard let self = self else { return }
            print("CapacitorTwilioVideo: disconnect timeout - forcing cleanup")
            self.completeDisconnect()
        }
    }

    private func completeDisconnect() {
        disconnectTimer?.invalidate()
        disconnectTimer = nil
        cleanupLocalMedia()
        room = nil
        remoteParticipant = nil
        let completion = disconnectCompletion
        disconnectCompletion = nil
        completion?()
    }

    private func cleanupLocalMedia() {
        localAudioTrack = nil
        localVideoTrack = nil
        cameraSource?.stopCapture()
        cameraSource = nil
    }

    deinit {
        disconnectTimer?.invalidate()
        room?.disconnect()
        cleanupLocalMedia()
    }
}

// MARK: - RoomDelegate

extension TwilioVideoViewController: RoomDelegate {

    func roomDidConnect(room: Room) {
        onEvent?("CONNECTED", ["roomName": room.name, "roomSid": room.sid])

        // Subscribe to existing participants
        if let participant = room.remoteParticipants.first {
            remoteParticipant = participant
            participant.delegate = self
            onEvent?("PARTICIPANT_CONNECTED", ["participantSid": participant.sid])
        }
    }

    func roomDidFailToConnect(room: Room, error: Error) {
        onEvent?("CONNECT_FAILURE", ["error": error.localizedDescription])
        self.room = nil
    }

    func roomDidDisconnect(room: Room, error: Error?) {
        if let error = error {
            onEvent?("DISCONNECTED_WITH_ERROR", ["error": error.localizedDescription])
        } else {
            onEvent?("DISCONNECTED", nil)
        }
        completeDisconnect()
    }

    func roomIsReconnecting(room: Room, error: Error) {
        onEvent?("RECONNECTING", ["error": error.localizedDescription])
    }

    func roomDidReconnect(room: Room) {
        onEvent?("RECONNECTED", nil)
    }

    func participantDidConnect(room: Room, participant: RemoteParticipant) {
        if remoteParticipant == nil {
            remoteParticipant = participant
            participant.delegate = self
        }
        onEvent?("PARTICIPANT_CONNECTED", ["participantSid": participant.sid])
    }

    func participantDidDisconnect(room: Room, participant: RemoteParticipant) {
        if remoteParticipant?.sid == participant.sid {
            // Remove remote video
            participant.remoteVideoTracks.forEach { publication in
                if let track = publication.remoteTrack {
                    track.removeRenderer(remoteVideoView)
                }
            }
            remoteParticipant = nil
        }
        onEvent?("PARTICIPANT_DISCONNECTED", ["participantSid": participant.sid])
    }
}

// MARK: - RemoteParticipantDelegate

extension TwilioVideoViewController: RemoteParticipantDelegate {

    func remoteParticipantDidPublishVideoTrack(participant: RemoteParticipant, publication: RemoteVideoTrackPublication) {
        // Track is published but not yet subscribed
    }

    func remoteParticipantDidUnpublishVideoTrack(participant: RemoteParticipant, publication: RemoteVideoTrackPublication) {
        // Track unpublished
    }

    func didSubscribeToVideoTrack(videoTrack: RemoteVideoTrack, publication: RemoteVideoTrackPublication, participant: RemoteParticipant) {
        videoTrack.addRenderer(remoteVideoView)
    }

    func didUnsubscribeFromVideoTrack(videoTrack: RemoteVideoTrack, publication: RemoteVideoTrackPublication, participant: RemoteParticipant) {
        videoTrack.removeRenderer(remoteVideoView)
    }

    func didSubscribeToAudioTrack(audioTrack: RemoteAudioTrack, publication: RemoteAudioTrackPublication, participant: RemoteParticipant) {
        // Audio is automatically played
    }

    func didUnsubscribeFromAudioTrack(audioTrack: RemoteAudioTrack, publication: RemoteAudioTrackPublication, participant: RemoteParticipant) {
        // Audio unsubscribed
    }
}

// MARK: - CameraSourceDelegate

extension TwilioVideoViewController: CameraSourceDelegate {
    func cameraSourceDidFail(source: CameraSource, error: Error) {
        print("CapacitorTwilioVideo: Camera source failed: \(error.localizedDescription)")
    }
}
