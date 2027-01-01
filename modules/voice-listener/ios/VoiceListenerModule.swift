import AVFoundation
import ExpoModulesCore
import Speech

/// Speech to text with Apple's newer recogniser (iOS 26). It has no online
/// mode, so the sound cannot leave the device. On anything older, or a device
/// that can't run it, `readiness` says "no" and the app shows no microphone.
public class VoiceListenerModule: Module {
  /// Holds a `Listener`, which only exists on iOS 26.
  private var listener: AnyObject?

  public func definition() -> ModuleDefinition {
    Name("VoiceListener")
    Events("words", "level", "end")

    AsyncFunction("readiness") { (lang: String) -> String in
      guard #available(iOS 26.0, *) else { return "no" }
      return await Listener.readiness(lang)
    }

    AsyncFunction("download") { (lang: String) in
      guard #available(iOS 26.0, *) else { return }
      try await Listener.download(lang)
    }

    AsyncFunction("askForMicrophone") { () -> Bool in
      await withCheckedContinuation { answer in
        AVAudioSession.sharedInstance().requestRecordPermission { answer.resume(returning: $0) }
      }
    }

    AsyncFunction("start") { (lang: String) in
      guard #available(iOS 26.0, *) else { throw VoiceError("Needs iOS 26") }
      await (self.listener as? Listener)?.close(nil)
      let next = Listener { [weak self] name, body in self?.sendEvent(name, body) }
      self.listener = next
      try await next.start(lang)
    }

    AsyncFunction("stop") {
      guard #available(iOS 26.0, *) else { return }
      await (self.listener as? Listener)?.stop()
    }

    AsyncFunction("abort") {
      guard #available(iOS 26.0, *) else { return }
      await (self.listener as? Listener)?.close(nil)
    }

    OnDestroy {
      guard #available(iOS 26.0, *), let open = self.listener as? Listener else { return }
      Task { await open.close(nil) }
    }
  }
}

struct VoiceError: LocalizedError {
  let errorDescription: String?
  init(_ said: String) { errorDescription = said }
}

/// One time listening. Microphone in, words out; closed once, for any reason.
@available(iOS 26.0, *)
@MainActor
final class Listener {
  private let send: (String, [String: Any]) -> Void
  private let engine = AVAudioEngine()
  private var analyzer: SpeechAnalyzer?
  private var sound: AsyncStream<AnalyzerInput>.Continuation?
  private var reading: Task<Void, Never>?
  private var watching: [NSObjectProtocol] = []
  private var tapped = false
  private var closed = false
  private var stopping = false

  nonisolated init(send: @escaping (String, [String: Any]) -> Void) {
    self.send = send
  }

  static func transcriber(_ lang: String) async -> SpeechTranscriber? {
    guard SpeechTranscriber.isAvailable,
      let locale = await SpeechTranscriber.supportedLocale(equivalentTo: Locale(identifier: lang))
    else { return nil }
    // Volatile results are the guesses that show while you speak.
    return SpeechTranscriber(
      locale: locale, transcriptionOptions: [], reportingOptions: [.volatileResults], attributeOptions: [])
  }

  static func readiness(_ lang: String) async -> String {
    guard let words = await transcriber(lang) else { return "no" }
    switch await AssetInventory.status(forModules: [words]) {
    case .installed: return "ready"
    case .unsupported: return "no"
    default: return "download"
    }
  }

  static func download(_ lang: String) async throws {
    guard let words = await transcriber(lang) else { throw VoiceError("No such language") }
    try await AssetInventory.assetInstallationRequest(supporting: [words])?.downloadAndInstall()
  }

  func start(_ lang: String) async throws {
    do {
      guard let words = await Listener.transcriber(lang) else { throw VoiceError("No such language") }
      let analyzer = SpeechAnalyzer(modules: [words])
      self.analyzer = analyzer
      guard let format = await SpeechAnalyzer.bestAvailableAudioFormat(compatibleWith: [words]) else {
        throw VoiceError("No sound format for this language")
      }
      let (stream, sound) = AsyncStream<AnalyzerInput>.makeStream()
      self.sound = sound
      reading = Task { [weak self] in
        do {
          for try await result in words.results {
            self?.said(String(result.text.characters), final: result.isFinal)
          }
          self?.close(nil)
        } catch {
          self?.close(error)
        }
      }
      try await analyzer.start(inputSequence: stream)
      // ✕ while it was starting.
      if closed { return }

      let session = AVAudioSession.sharedInstance()
      try session.setCategory(.playAndRecord, mode: .default, options: [.duckOthers, .allowBluetoothHFP, .defaultToSpeaker])
      try session.setActive(true, options: .notifyOthersOnDeactivation)
      try listen(as: format, into: sound)
      watch()
    } catch {
      close(nil, quietly: true)
      throw error
    }
  }

  private func listen(as format: AVAudioFormat, into sound: AsyncStream<AnalyzerInput>.Continuation) throws {
    let input = engine.inputNode
    let from = input.outputFormat(forBus: 0)
    guard from.sampleRate > 0, let converter = AVAudioConverter(from: from, to: format) else {
      throw VoiceError("The microphone gave no sound")
    }
    // Without this the first moments are lost to the converter warming up.
    converter.primeMethod = .none
    let send = self.send
    // Called on the sound thread, not the main one: @Sendable says so, or Swift
    // may stop the app at the first sound.
    input.installTap(onBus: 0, bufferSize: 4096, format: from) { @Sendable buffer, _ in
      send("level", ["level": Listener.loudness(buffer)])
      let room = AVAudioFrameCount((Double(buffer.frameLength) * format.sampleRate / from.sampleRate).rounded(.up))
      guard let out = AVAudioPCMBuffer(pcmFormat: format, frameCapacity: max(room, 1)) else { return }
      var given = false
      var problem: NSError?
      converter.convert(to: out, error: &problem) { _, status in
        status.pointee = given ? .noDataNow : .haveData
        defer { given = true }
        return given ? nil : buffer
      }
      if problem == nil, out.frameLength > 0 { sound.yield(AnalyzerInput(buffer: out)) }
    }
    tapped = true
    engine.prepare()
    try engine.start()
  }

  /// 0 to 1, from a quiet room to a raised voice.
  nonisolated static func loudness(_ buffer: AVAudioPCMBuffer) -> Double {
    guard let samples = buffer.floatChannelData?[0], buffer.frameLength > 0 else { return 0 }
    var sum: Float = 0
    for i in 0..<Int(buffer.frameLength) { sum += samples[i] * samples[i] }
    let decibels = 20 * log10(max(sqrt(sum / Float(buffer.frameLength)), 0.000_01))
    return Double(min(1, max(0, (decibels + 50) / 35)))
  }

  /// A call, Siri or an alarm, or headphones pulled out: stop, keep the words.
  private func watch() {
    let centre = NotificationCenter.default
    let stop: @Sendable (Notification) -> Void = { [weak self] _ in Task { @MainActor in await self?.stop() } }
    watching = [
      centre.addObserver(forName: AVAudioSession.interruptionNotification, object: nil, queue: .main, using: stop),
      centre.addObserver(forName: .AVAudioEngineConfigurationChange, object: engine, queue: .main, using: stop),
    ]
  }

  private func said(_ text: String, final: Bool) {
    if !closed { send("words", ["text": text, "final": final]) }
  }

  private func silence() {
    for one in watching { NotificationCenter.default.removeObserver(one) }
    watching = []
    if tapped { engine.inputNode.removeTap(onBus: 0) }
    tapped = false
    engine.stop()
    sound?.finish()
    try? AVAudioSession.sharedInstance().setActive(false, options: .notifyOthersOnDeactivation)
  }

  /// The microphone goes off at once; the last words follow, then "end".
  func stop() async {
    if closed || stopping { return }
    stopping = true
    silence()
    do {
      try await analyzer?.finalizeAndFinishThroughEndOfInput()
    } catch {
      close(error)
    }
  }

  func close(_ error: Error?, quietly: Bool = false) {
    if closed { return }
    closed = true
    if !stopping { silence() }
    reading?.cancel()
    let analyzer = self.analyzer
    Task { await analyzer?.cancelAndFinishNow() }
    if quietly { return }
    send("end", error.map { ["error": $0.localizedDescription] } ?? [:])
  }
}
