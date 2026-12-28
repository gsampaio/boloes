import MetalKit
import UIKit

/// Pipelines, meshes and textures for the printer. Built once and reused by every check.
final class PrinterGPU {
    static let shared = PrinterGPU()
    static let color = MTLPixelFormat.bgra8Unorm_srgb, depth = MTLPixelFormat.depth32Float, samples = 4
    static let maxCoins = 150
    private static let shadowSize = 2048, ring = 3

    // Mirrors of the structs in Shaders.metal.
    private struct Frame { var view, light: float4x4; var eye, sun, desk, glow, settings: SIMD4<Float> }
    private struct Object { var model: float4x4; var color, material: SIMD4<Float> }
    private enum Kind: Float { case lit, print, plain, floor, contact, paper, slip, coin, glass }

    /// Everything that changes from one frame to the next.
    struct Drawing {
        var camera: float4x4, eye: P3, night: Bool, desk: P3, paperBack: P3
        var body = matrix_identity_float4x4, key = matrix_identity_float4x4, paper = matrix_identity_float4x4
        var paperMesh: [Vertex] = []
        var lamps = 0
        var slotGlow: Float = 0
        var height: Float = 0
        var slip: float4x4?
        var coins: [float4x4] = []
    }

    private struct Mesh { var buffer: MTLBuffer; var count: Int }

    let device: MTLDevice
    private let queue: MTLCommandQueue
    private let main, backdrop, shadow: MTLRenderPipelineState
    private let writeDepth, readDepth: MTLDepthStencilState
    private let shadowMap: MTLTexture
    private let grain: MTLTexture
    private let shell, gaps, cutter, keycap, lampMesh, displayMesh, glowMesh, wordMesh, digitMesh, keyLabelMesh, slipMesh, coinMesh, floorMesh, contactMesh: Mesh
    private let paperBuffers, coinBuffers: [MTLBuffer]
    private let wordmark, digits, keyLabel, display, slip, coinFace: Picture
    private let paperTexture: MTLTexture
    private var frameIndex = 0
    private let inFlight = DispatchSemaphore(value: ring)

    private init?() {
        guard let device = MTLCreateSystemDefaultDevice(), let queue = device.makeCommandQueue(),
              let library = device.makeDefaultLibrary() else { return nil }
        self.device = device
        self.queue = queue

        func pipeline(_ vertex: String, _ fragment: String?, blend: Bool, shadow: Bool = false) -> MTLRenderPipelineState? {
            let d = MTLRenderPipelineDescriptor()
            d.vertexFunction = library.makeFunction(name: vertex)
            d.fragmentFunction = fragment.flatMap(library.makeFunction)
            d.depthAttachmentPixelFormat = Self.depth
            if !shadow {
                d.rasterSampleCount = Self.samples
                let c = d.colorAttachments[0]!
                c.pixelFormat = Self.color
                c.isBlendingEnabled = blend // premultiplied
                c.destinationRGBBlendFactor = .oneMinusSourceAlpha
                c.destinationAlphaBlendFactor = .oneMinusSourceAlpha
            }
            return try? device.makeRenderPipelineState(descriptor: d)
        }
        func depthState(write: Bool) -> MTLDepthStencilState? {
            let d = MTLDepthStencilDescriptor()
            d.depthCompareFunction = .lessEqual
            d.isDepthWriteEnabled = write
            return device.makeDepthStencilState(descriptor: d)
        }
        func mesh(_ shape: Shape3D) -> Mesh? {
            device.makeBuffer(bytes: shape.vertices, length: MemoryLayout<Vertex>.stride * shape.vertices.count).map { Mesh(buffer: $0, count: shape.vertices.count) }
        }
        let map = MTLTextureDescriptor.texture2DDescriptor(pixelFormat: Self.depth, width: Self.shadowSize, height: Self.shadowSize, mipmapped: false)
        map.usage = [.renderTarget, .shaderRead]
        map.storageMode = .private
        let z = PrinterBody.front
        var lamp = Shape3D()
        lamp.plate(0.042, 0.12, radius: 0.02, depth: 0.006)
        let paper = MTLTextureDescriptor.texture2DDescriptor(pixelFormat: Self.color, width: Int(PaperRoll.width * PaperRoll.scale),
                                                             height: Int(PaperRoll.window * PaperRoll.scale), mipmapped: false)
        guard let main = pipeline("printerVertex", "printerFragment", blend: true),
              let backdrop = pipeline("backdropVertex", "backdropFragment", blend: false),
              let shadow = pipeline("shadowVertex", nil, blend: false, shadow: true),
              let writeDepth = depthState(write: true), let readDepth = depthState(write: false),
              let shadowMap = device.makeTexture(descriptor: map), let paperTexture = device.makeTexture(descriptor: paper), let grain = Self.makeGrain(device, queue),
              let shell = mesh(PrinterBody.shell), let gaps = mesh(PrinterBody.shadowGaps), let cutter = mesh(PrinterBody.cutter),
              let keycap = mesh(PrinterBody.keycap), let lampMesh = mesh(lamp),
              let displayMesh = mesh(.quad(2.92, 0.63, at: P3(0, 1.2, z + 0.016))),
              let glowMesh = mesh(.quad(2.86, 0.014, at: P3(0, 0.235, z + 0.012))),
              let wordMesh = mesh(.quad(0.8, 0.24, at: P3(-1.09, 1.72, z + 0.004))),
              let digitMesh = mesh(.quad(1.1, 0.13, at: P3(-0.995, 0.505, z + 0.004))),
              let keyLabelMesh = mesh(.quad(1.52, 0.4, at: P3(0, 0, 0.031))),
              let slipMesh = mesh(.quad(2.8, 3.74)), let coinMesh = mesh(.coin(radius: 0.19, height: 0.05)),
              let floorMesh = mesh(.floor(30, 30, at: .zero)), let contactMesh = mesh(.floor(6, 6.1, at: P3(0, 0.004, -0.25))),
              let wordmark = Picture(device, 320, 96), let digits = Picture(device, 440, 52), let keyLabel = Picture(device, 608, 160),
              let display = Picture(device, 1168, 252, copies: Self.ring), let slip = Picture(device, 748, 1000), let coinFace = Picture(device, 128, 128)
        else { return nil }
        (self.main, self.backdrop, self.shadow, self.writeDepth, self.readDepth) = (main, backdrop, shadow, writeDepth, readDepth)
        self.paperTexture = paperTexture
        (self.shadowMap, self.grain, self.shell, self.gaps, self.cutter, self.keycap) = (shadowMap, grain, shell, gaps, cutter, keycap)
        (self.lampMesh, self.displayMesh, self.glowMesh, self.wordMesh, self.digitMesh) = (lampMesh, displayMesh, glowMesh, wordMesh, digitMesh)
        (self.keyLabelMesh, self.slipMesh, self.coinMesh, self.floorMesh, self.contactMesh) = (keyLabelMesh, slipMesh, coinMesh, floorMesh, contactMesh)
        (self.wordmark, self.digits, self.keyLabel, self.display, self.slip, self.coinFace) = (wordmark, digits, keyLabel, display, slip, coinFace)
        paperBuffers = (0..<Self.ring).compactMap { _ in device.makeBuffer(length: MemoryLayout<Vertex>.stride * 600) }
        coinBuffers = (0..<Self.ring).compactMap { _ in device.makeBuffer(length: MemoryLayout<Object>.stride * Self.maxCoins) }
        guard paperBuffers.count == Self.ring, coinBuffers.count == Self.ring else { return nil }

        wordmark.paint { _, size in
            let font = Typeface.slip(62, 800)
            ("bolão" as NSString).draw(at: CGPoint(x: 2, y: size.height / 2 - font.lineHeight / 2), withAttributes: [.font: font, .foregroundColor: UIColor(hex: 0x8b8f93)])
        }
        digits.paint { _, size in
            for i in 0..<6 {
                let x = (-1.42 + Double(i) * 0.17 + 0.995 + 0.55) * 400
                Picture.centered("\(i + 1)", .systemFont(ofSize: 36, weight: .medium), UIColor(hex: 0x85898d), at: CGPoint(x: x, y: size.height / 2))
            }
        }
        coinFace.paint { c, size in
            c.setFillColor(UIColor(hex: 0xffd267).cgColor)
            c.fill(CGRect(origin: .zero, size: size))
            c.setStrokeColor(UIColor(hex: 0xa86d12).cgColor)
            c.setLineWidth(6)
            c.strokeEllipse(in: CGRect(x: 16, y: 16, width: 96, height: 96))
            c.setFillColor(UIColor(hex: 0xa86d12).cgColor)
            PaperArt.drawClover(c, x: 64, y: 64, scale: 1.25)
        }
    }

    // MARK: Textures

    private static func makeGrain(_ device: MTLDevice, _ queue: MTLCommandQueue) -> MTLTexture? {
        let d = MTLTextureDescriptor.texture2DDescriptor(pixelFormat: .r8Unorm, width: 256, height: 256, mipmapped: true)
        guard let texture = device.makeTexture(descriptor: d) else { return nil }
        let bytes = (0..<256 * 256).map { _ in UInt8.random(in: 110...180) }
        texture.replace(region: MTLRegionMake2D(0, 0, 256, 256), mipmapLevel: 0, withBytes: bytes, bytesPerRow: 256)
        if let commands = queue.makeCommandBuffer(), let blit = commands.makeBlitCommandEncoder() {
            blit.generateMipmaps(for: texture)
            blit.endEncoding()
            commands.commit()
        }
        return texture
    }

    /// Copies a freshly painted strip into the paper loop. It was off screen until now, so one texture is enough.
    func uploadPaper(_ canvas: CGContext, rows: Int, to row: Int) {
        guard let data = canvas.data else { return }
        paperTexture.replace(region: MTLRegionMake2D(0, row, canvas.width, rows), mipmapLevel: 0, withBytes: data, bytesPerRow: canvas.bytesPerRow)
    }

    func paintKey(_ title: String) {
        keyLabel.paint { _, size in
            Picture.centered(title, .systemFont(ofSize: 64, weight: .semibold), UIColor(hex: 0xf1f2f3), at: CGPoint(x: size.width / 2, y: size.height / 2))
        }
    }

    func paintDisplay(caption: String, value: String, progress: Double?, alpha: Double) {
        display.paint { c, size in
            c.setFillColor(UIColor(hex: 0x060708).cgColor)
            c.fill(CGRect(origin: .zero, size: size))
            (caption as NSString).draw(at: CGPoint(x: 40, y: 22), withAttributes: [.font: UIFont.systemFont(ofSize: 48, weight: .medium), .foregroundColor: UIColor(hex: 0x969ba1, alpha: alpha)])
            (value as NSString).draw(at: CGPoint(x: 36, y: 74), withAttributes: [.font: UIFont.monospacedDigitSystemFont(ofSize: 102, weight: .semibold), .foregroundColor: UIColor(hex: 0xf4f5f6, alpha: alpha)])
            guard let progress else { return }
            let track = CGRect(x: 40, y: size.height - 34, width: size.width - 80, height: 6)
            c.setFillColor(UIColor(hex: 0x2a2d31).cgColor)
            c.fill(track)
            c.setFillColor(UIColor(hex: 0xf4f5f6).cgColor)
            c.fill(CGRect(x: track.minX, y: track.minY, width: track.width * progress, height: 6))
        }
    }

    func paintSlip(_ draw: [Int], style: UIUserInterfaceStyle) {
        UITraitCollection(userInterfaceStyle: style).performAsCurrent {
            slip.paint { c, size in
                Ink.paper.setFill()
                c.fill(CGRect(origin: .zero, size: size))
                Ink.field.setFill()
                c.fill(CGRect(x: 16, y: 150, width: 716, height: 834))
                Ink.ink.setFill()
                PaperArt.drawClover(c, x: 70, y: 76, scale: 1.1)
                let title = Typeface.slip(74, 800)
                ("resultado" as NSString).draw(at: CGPoint(x: 118, y: 76 - title.lineHeight / 2), withAttributes: [.font: title, .foregroundColor: Ink.ink])
                for i in 0..<60 {
                    let x = CGFloat(96 + i % 10 * 66), y = CGFloat(290 + i / 10 * 112)
                    Picture.centered("[\(Words.two(i + 1))]", Typeface.slip(32), Ink.number, at: CGPoint(x: x, y: y))
                    if i % 10 == 0 {
                        Ink.ink.setFill()
                        c.fill(CGRect(x: 28, y: y - 8, width: 26, height: 16))
                    }
                    guard draw.contains(i + 1) else { continue }
                    Ink.pen.setStroke()
                    c.setLineWidth(9)
                    c.setLineCap(.round)
                    c.addLines(between: (0..<7).map { CGPoint(x: x + ($0 % 2 == 1 ? 26 : -26), y: y - 15 + CGFloat($0) * 5) })
                    c.strokePath()
                }
            }
        }
    }

    // MARK: Drawing

    private static let sunPosition = P3(-2.6, 10, 5.5)
    private static let light = float4x4.orthographic(left: -4, right: 4, bottom: -3, top: 7, near: 1, far: 22) * .look(from: sunPosition, at: .zero)
    private static let identity = matrix_identity_float4x4

    func draw(_ d: Drawing, in view: MTKView) {
        inFlight.wait()
        guard let commands = queue.makeCommandBuffer() else { inFlight.signal(); return }
        let semaphore = inFlight
        commands.addCompletedHandler { @Sendable _ in semaphore.signal() }
        defer { commands.commit() }

        frameIndex = (frameIndex + 1) % Self.ring
        let paperBuffer = paperBuffers[frameIndex], coinBuffer = coinBuffers[frameIndex]
        d.paperMesh.withUnsafeBytes { paperBuffer.contents().copyMemory(from: $0.baseAddress!, byteCount: min($0.count, paperBuffer.length)) }
        let coinObjects = d.coins.map { Object(model: $0, color: SIMD4(P3.hex(0xe9a92e).linear, 1), material: SIMD4(0.3, 0.85, 0, Kind.coin.rawValue)) }
        coinObjects.withUnsafeBytes { if let base = $0.baseAddress { coinBuffer.contents().copyMemory(from: base, byteCount: $0.count) } }

        var frame = Frame(view: d.camera, light: Self.light, eye: SIMD4(d.eye, 1),
                          sun: SIMD4(simd_normalize(Self.sunPosition), d.night ? 2 : 2.4), desk: SIMD4(d.desk, 1),
                          glow: SIMD4(P3.hex(d.night ? 0x3b3e43 : 0xffffff), 1),
                          settings: SIMD4(d.night ? 1.25 : 1.12, PrinterBody.front + 0.012, 0, 0))
        let paper = Mesh(buffer: paperBuffer, count: d.paperMesh.count)

        func submit(_ e: MTLRenderCommandEncoder, _ mesh: Mesh, _ kind: Kind, _ model: float4x4, _ color: P3 = P3(1, 1, 1), alpha: Float = 1,
                    rough: Float = 0.5, metal: Float = 0, bump: Float = 0, image: MTLTexture? = nil) {
            var object = Object(model: model, color: SIMD4(color, alpha), material: SIMD4(rough, metal, bump, kind.rawValue))
            e.setVertexBuffer(mesh.buffer, offset: 0, index: 0)
            e.setVertexBytes(&object, length: MemoryLayout<Object>.stride, index: 1)
            if let image { e.setFragmentTexture(image, index: 0) }
            e.drawPrimitives(type: .triangle, vertexStart: 0, vertexCount: mesh.count)
        }
        func submitCoins(_ e: MTLRenderCommandEncoder) {
            guard !d.coins.isEmpty else { return }
            e.setVertexBuffer(coinMesh.buffer, offset: 0, index: 0)
            e.setVertexBuffer(coinBuffer, offset: 0, index: 1)
            e.setFragmentTexture(coinFace.texture, index: 0)
            e.drawPrimitives(type: .triangle, vertexStart: 0, vertexCount: coinMesh.count, instanceCount: d.coins.count)
        }

        let shadowPass = MTLRenderPassDescriptor()
        shadowPass.depthAttachment.texture = shadowMap
        shadowPass.depthAttachment.loadAction = .clear
        shadowPass.depthAttachment.storeAction = .store
        if let e = commands.makeRenderCommandEncoder(descriptor: shadowPass) {
            e.setRenderPipelineState(shadow)
            e.setDepthStencilState(writeDepth)
            e.setDepthBias(2, slopeScale: 2, clamp: 0.01)
            e.setVertexBytes(&frame, length: MemoryLayout<Frame>.stride, index: 2)
            submit(e, shell, .lit, d.body)
            submit(e, gaps, .lit, d.body)
            submit(e, paper, .lit, d.paper)
            if let slip = d.slip { submit(e, slipMesh, .lit, slip) }
            submitCoins(e)
            e.endEncoding()
        }

        guard let pass = view.currentRenderPassDescriptor, let drawable = view.currentDrawable,
              let e = commands.makeRenderCommandEncoder(descriptor: pass) else { return }
        e.setVertexBytes(&frame, length: MemoryLayout<Frame>.stride, index: 2)
        e.setFragmentBytes(&frame, length: MemoryLayout<Frame>.stride, index: 2)
        e.setFragmentTexture(coinFace.texture, index: 0)
        e.setFragmentTexture(shadowMap, index: 1)
        e.setFragmentTexture(grain, index: 2)

        e.setDepthStencilState(readDepth)
        e.setRenderPipelineState(backdrop)
        e.drawPrimitives(type: .triangle, vertexStart: 0, vertexCount: 3)
        e.setRenderPipelineState(main)
        submit(e, floorMesh, .floor, Self.identity, alpha: d.night ? 0.35 : 0.1)
        if d.height > -0.1 {
            let spread = 1 / (1 + max(0, d.height) * 0.25)
            submit(e, contactMesh, .contact, .scale(P3(spread, 1, spread)), alpha: (d.night ? 0.85 : 0.42) * spread)
        }

        e.setDepthStencilState(writeDepth)
        submit(e, shell, .lit, d.body, P3.hex(d.night ? 0x1d1f21 : 0x1b1c1e).linear, rough: 0.56, bump: 0.35)
        submit(e, gaps, .lit, d.body, P3.hex(0x08090a).linear, rough: 0.8)
        submit(e, cutter, .lit, d.body, P3.hex(0x8d9296).linear, rough: 0.35, metal: 1)
        submit(e, keycap, .lit, d.key, P3.hex(d.night ? 0x2f3235 : 0x26282b).linear, rough: 0.5, bump: 0.3)
        submit(e, displayMesh, .glass, d.body, image: display.texture)
        for i in 0..<6 {
            submit(e, lampMesh, .plain, d.body * .translate(P3(-1.42 + Float(i) * 0.17, 0.66, PrinterBody.front + 0.002)),
                   P3.hex(i < d.lamps ? 0x5b9bff : 0x3a3d41).linear)
        }
        submitCoins(e)
        submit(e, paper, .paper, d.paper, d.paperBack, image: paperTexture)
        if let model = d.slip { submit(e, slipMesh, .slip, model, image: slip.texture) }

        e.setDepthStencilState(readDepth)
        submit(e, wordMesh, .print, d.body, image: wordmark.texture)
        submit(e, digitMesh, .print, d.body, image: digits.texture)
        submit(e, keyLabelMesh, .print, d.key, image: keyLabel.texture)
        if d.slotGlow > 0 { submit(e, glowMesh, .plain, d.body, P3.hex(0x6aa4ff).linear, alpha: d.slotGlow) }
        e.endEncoding()
        commands.present(drawable)
    }
}

/// A texture painted with Core Graphics, in UIKit coordinates.
final class Picture {
    private let context: CGContext
    private let textures: [MTLTexture]
    private var index = 0
    var texture: MTLTexture { textures[index] }

    /// Pictures that change on screen keep a few copies, so the GPU never reads one being written.
    init?(_ device: MTLDevice, _ width: Int, _ height: Int, copies: Int = 2) {
        let d = MTLTextureDescriptor.texture2DDescriptor(pixelFormat: PrinterGPU.color, width: width, height: height, mipmapped: false)
        textures = (0..<copies).compactMap { _ in device.makeTexture(descriptor: d) }
        guard textures.count == copies, let space = CGColorSpace(name: CGColorSpace.sRGB),
              let context = CGContext(data: nil, width: width, height: height, bitsPerComponent: 8, bytesPerRow: width * 4, space: space,
                                      bitmapInfo: CGImageAlphaInfo.premultipliedFirst.rawValue | CGBitmapInfo.byteOrder32Little.rawValue)
        else { return nil }
        context.translateBy(x: 0, y: CGFloat(height))
        context.scaleBy(x: 1, y: -1)
        self.context = context
    }

    func paint(_ draw: (CGContext, CGSize) -> Void) {
        let size = CGSize(width: context.width, height: context.height)
        context.clear(CGRect(origin: .zero, size: size))
        UIGraphicsPushContext(context)
        draw(context, size)
        UIGraphicsPopContext()
        index = (index + 1) % textures.count
        guard let data = context.data else { return }
        texture.replace(region: MTLRegionMake2D(0, 0, context.width, context.height), mipmapLevel: 0, withBytes: data, bytesPerRow: context.bytesPerRow)
    }

    static func centered(_ text: String, _ font: UIFont, _ color: UIColor, at p: CGPoint) {
        let attributes: [NSAttributedString.Key: Any] = [.font: font, .foregroundColor: color]
        let size = (text as NSString).size(withAttributes: attributes)
        (text as NSString).draw(at: CGPoint(x: p.x - size.width / 2, y: p.y - size.height / 2), withAttributes: attributes)
    }
}
