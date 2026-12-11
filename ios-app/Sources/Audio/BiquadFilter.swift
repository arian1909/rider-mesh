import Foundation

final class BiquadFilter {
    private let b0: Float
    private let b1: Float
    private let b2: Float
    private let a1: Float
    private let a2: Float
    private var z1: Float = 0
    private var z2: Float = 0

    private init(b0: Float, b1: Float, b2: Float, a1: Float, a2: Float) {
        self.b0 = b0
        self.b1 = b1
        self.b2 = b2
        self.a1 = a1
        self.a2 = a2
    }

    func reset() {
        z1 = 0
        z2 = 0
    }

    func processSample(_ x: Float) -> Float {
        let y = b0 * x + z1
        z1 = b1 * x - a1 * y + z2
        z2 = b2 * x - a2 * y
        return y
    }

    func processBufferInPlace(_ buffer: inout [Float]) {
        for i in buffer.indices {
            buffer[i] = processSample(buffer[i])
        }
    }

    static func highPass(sampleRate: Int, cutoffHz: Float, q: Float = 0.70710677) -> BiquadFilter {
        let w0 = Float(2.0 * Double.pi * Double(cutoffHz) / Double(sampleRate))
        let cosW0 = cosf(w0)
        let sinW0 = sinf(w0)
        let alpha = sinW0 / (2.0 * q)

        let b0Raw = (1.0 + cosW0) / 2.0
        let b1Raw = -(1.0 + cosW0)
        let b2Raw = (1.0 + cosW0) / 2.0
        let a0 = 1.0 + alpha
        let a1Raw = -2.0 * cosW0
        let a2Raw = 1.0 - alpha

        return BiquadFilter(
            b0: b0Raw / a0,
            b1: b1Raw / a0,
            b2: b2Raw / a0,
            a1: a1Raw / a0,
            a2: a2Raw / a0
        )
    }

    static func lowPass(sampleRate: Int, cutoffHz: Float, q: Float = 0.70710677) -> BiquadFilter {
        let w0 = Float(2.0 * Double.pi * Double(cutoffHz) / Double(sampleRate))
        let cosW0 = cosf(w0)
        let sinW0 = sinf(w0)
        let alpha = sinW0 / (2.0 * q)

        let b0Raw = (1.0 - cosW0) / 2.0
        let b1Raw = 1.0 - cosW0
        let b2Raw = (1.0 - cosW0) / 2.0
        let a0 = 1.0 + alpha
        let a1Raw = -2.0 * cosW0
        let a2Raw = 1.0 - alpha

        return BiquadFilter(
            b0: b0Raw / a0,
            b1: b1Raw / a0,
            b2: b2Raw / a0,
            a1: a1Raw / a0,
            a2: a2Raw / a0
        )
    }

    static func peakingEq(sampleRate: Int, centerHz: Float, q: Float, gainDb: Float) -> BiquadFilter {
        let a = powf(10.0, gainDb / 40.0)
        let w0 = Float(2.0 * Double.pi * Double(centerHz) / Double(sampleRate))
        let cosW0 = cosf(w0)
        let sinW0 = sinf(w0)
        let alpha = sinW0 / (2.0 * q)

        let b0Raw = 1.0 + alpha * a
        let b1Raw = -2.0 * cosW0
        let b2Raw = 1.0 - alpha * a
        let a0 = 1.0 + alpha / a
        let a1Raw = -2.0 * cosW0
        let a2Raw = 1.0 - alpha / a

        return BiquadFilter(
            b0: b0Raw / a0,
            b1: b1Raw / a0,
            b2: b2Raw / a0,
            a1: a1Raw / a0,
            a2: a2Raw / a0
        )
    }
}
