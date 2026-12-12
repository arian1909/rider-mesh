import AVFoundation
import SwiftUI

struct QrScannerSheet: View {
    let strings: AppStrings
    let palette: RiderPalette
    let onScannedConvoy: (ConvoyConfig) -> Void
    let onDismiss: () -> Void

    @State private var cameraAuthorized: Bool = AVCaptureDevice.authorizationStatus(for: .video) == .authorized

    var body: some View {
        NavigationView {
            ZStack {
                palette.bgCanvas.ignoresSafeArea()
                VStack(spacing: 16) {
                    Text(cameraAuthorized ? strings.scanQrHint : strings.scanQrPermHint)
                        .font(.subheadline)
                        .foregroundColor(palette.textSecondary)
                        .multilineTextAlignment(.center)
                        .padding(.horizontal, 20)

                    if cameraAuthorized {
                        ZStack {
                            CameraQrRepresentable { payload in
                                if let cfg = ConvoyConfig.fromQrPayload(payload) {
                                    onScannedConvoy(cfg)
                                }
                            }
                            .frame(width: 260, height: 260)
                            .clipShape(RoundedRectangle(cornerRadius: 18))
                            .overlay(
                                RoundedRectangle(cornerRadius: 18)
                                    .stroke(palette.accentSilver, lineWidth: 1.5)
                            )

                            RoundedRectangle(cornerRadius: 14)
                                .stroke(palette.liveTactical.opacity(0.9), lineWidth: 2)
                                .frame(width: 175, height: 175)
                        }
                    } else {
                        Button {
                            let status = AVCaptureDevice.authorizationStatus(for: .video)
                            if status == .notDetermined {
                                AVCaptureDevice.requestAccess(for: .video) { granted in
                                    DispatchQueue.main.async {
                                        self.cameraAuthorized = granted
                                    }
                                }
                            } else if let url = URL(string: UIApplication.openSettingsURLString) {
                                UIApplication.shared.open(url)
                            }
                        } label: {
                            Text(strings.setupAllowBtn)
                                .font(.headline.bold())
                                .foregroundColor(palette.heroOnAccent)
                                .padding(.horizontal, 20)
                                .padding(.vertical, 12)
                                .background(palette.accentPrimary)
                                .cornerRadius(12)
                        }
                    }
                    Spacer()
                }
                .padding(.top, 20)
            }
            .navigationTitle(strings.scanQrTitle)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(strings.cancelBtn, action: onDismiss)
                }
            }
            .onAppear {
                let status = AVCaptureDevice.authorizationStatus(for: .video)
                if status == .notDetermined {
                    AVCaptureDevice.requestAccess(for: .video) { granted in
                        DispatchQueue.main.async {
                            self.cameraAuthorized = granted
                        }
                    }
                } else {
                    cameraAuthorized = (status == .authorized)
                }
            }
        }
    }
}

private struct CameraQrRepresentable: UIViewControllerRepresentable {
    let onDetectedString: (String) -> Void

    func makeUIViewController(context: Context) -> QrScannerViewController {
        let vc = QrScannerViewController()
        vc.onDetectedString = onDetectedString
        return vc
    }

    func updateUIViewController(_ uiViewController: QrScannerViewController, context: Context) {}
}

private final class QrScannerViewController: UIViewController, AVCaptureMetadataOutputObjectsDelegate {
    var onDetectedString: ((String) -> Void)?
    private var captureSession: AVCaptureSession?
    private var previewLayer: AVCaptureVideoPreviewLayer?
    private var didDeliverResult = false

    override func viewDidLoad() {
        super.viewDidLoad()
        view.backgroundColor = .black

        let session = AVCaptureSession()
        guard let videoDevice = AVCaptureDevice.default(for: .video),
              let videoInput = try? AVCaptureDeviceInput(device: videoDevice),
              session.canAddInput(videoInput) else {
            return
        }
        session.addInput(videoInput)

        let metadataOutput = AVCaptureMetadataOutput()
        guard session.canAddOutput(metadataOutput) else { return }
        session.addOutput(metadataOutput)
        metadataOutput.setMetadataObjectsDelegate(self, queue: DispatchQueue.main)
        metadataOutput.metadataObjectTypes = [.qr]

        let preview = AVCaptureVideoPreviewLayer(session: session)
        preview.frame = view.bounds
        preview.videoGravity = .resizeAspectFill
        view.layer.addSublayer(preview)

        self.captureSession = session
        self.previewLayer = preview

        DispatchQueue.global(qos: .userInitiated).async {
            session.startRunning()
        }
    }

    override func viewDidLayoutSubviews() {
        super.viewDidLayoutSubviews()
        previewLayer?.frame = view.bounds
    }

    override func viewWillDisappear(_ animated: Bool) {
        super.viewWillDisappear(animated)
        if let session = captureSession, session.isRunning {
            DispatchQueue.global(qos: .userInitiated).async {
                session.stopRunning()
            }
        }
    }

    func metadataOutput(
        _ output: AVCaptureMetadataOutput,
        didOutput metadataObjects: [AVMetadataObject],
        from connection: AVCaptureConnection
    ) {
        guard !didDeliverResult,
              let obj = metadataObjects.first as? AVMetadataMachineReadableCodeObject,
              let str = obj.stringValue else { return }
        if ConvoyConfig.fromQrPayload(str) != nil {
            didDeliverResult = true
            captureSession?.stopRunning()
            onDetectedString?(str)
        }
    }
}
