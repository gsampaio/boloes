import CoreGraphics
import simd

struct Vertex {
    var position: SIMD4<Float>
    var normal: SIMD4<Float>
    var uv: SIMD4<Float>
}

typealias P3 = SIMD3<Float>

/// Builds triangle lists. Surfaces are drawn on both sides, so winding does not matter.
struct Shape3D {
    var vertices: [Vertex] = []
    var transform = matrix_identity_float4x4

    mutating func triangle(_ a: P3, _ b: P3, _ c: P3, normals: (P3, P3, P3)? = nil, uvs: (SIMD2<Float>, SIMD2<Float>, SIMD2<Float>)? = nil) {
        let cross = simd_cross(b - a, c - a)
        guard simd_length_squared(cross) > 1e-14 else { return }
        let flat = simd_normalize(cross), n = normals ?? (flat, flat, flat)
        for (p, normal, uv) in [(a, n.0, uvs?.0), (b, n.1, uvs?.1), (c, n.2, uvs?.2)] {
            let w = transform * SIMD4(p, 1), m = transform * SIMD4(normal, 0)
            let grain = SIMD2(p.x + p.z, p.y + p.z * 0.6) * 1.6
            vertices.append(Vertex(position: SIMD4(w.x, w.y, w.z, 1), normal: m, uv: SIMD4((uv ?? grain).x, (uv ?? grain).y, 0, 0)))
        }
    }

    /// Smooth surface through rows of points.
    mutating func grid(_ rows: [[P3]], closed: Bool = false) {
        let h = rows.count, w = rows[0].count
        var normals = Array(repeating: Array(repeating: P3.zero, count: w), count: h)
        for i in 0..<(h - 1) {
            for j in 0..<(w - 1) {
                let a = rows[i][j], b = rows[i][j + 1], c = rows[i + 1][j], d = rows[i + 1][j + 1]
                let n1 = simd_cross(b - a, c - a), n2 = simd_cross(b - c, d - c)
                for (r, s, n) in [(i, j, n1), (i, j + 1, n1), (i + 1, j, n1), (i, j + 1, n2), (i + 1, j + 1, n2), (i + 1, j, n2)] { normals[r][s] += n }
            }
        }
        for i in 0..<h {
            if closed { let sum = normals[i][0] + normals[i][w - 1]; normals[i][0] = sum; normals[i][w - 1] = sum }
            for j in 0..<w where simd_length_squared(normals[i][j]) > 0 { normals[i][j] = simd_normalize(normals[i][j]) }
        }
        for i in 0..<(h - 1) {
            for j in 0..<(w - 1) {
                triangle(rows[i][j], rows[i][j + 1], rows[i + 1][j], normals: (normals[i][j], normals[i][j + 1], normals[i + 1][j]))
                triangle(rows[i][j + 1], rows[i + 1][j + 1], rows[i + 1][j], normals: (normals[i][j + 1], normals[i + 1][j + 1], normals[i + 1][j]))
            }
        }
    }

    mutating func fan(_ points: [P3], normal: P3) {
        for i in 1..<(points.count - 1) { triangle(points[0], points[i], points[i + 1], normals: (normal, normal, normal)) }
    }

    /// Skin stretched over cross-sections, with both ends closed.
    mutating func loft(_ zs: [Float], _ section: (Float) -> [SIMD2<Float>]) {
        let rows = zs.map { z in section(z).map { P3($0.x, $0.y, z) } }
        grid(rows)
        fan(rows[0], normal: P3(0, 0, 1))
        fan(rows[rows.count - 1], normal: P3(0, 0, -1))
    }

    mutating func box(_ size: P3, at c: P3) {
        let h = size / 2
        for axis in 0..<3 {
            for side in [Float(-1), 1] {
                var n = P3.zero, u = P3.zero, v = P3.zero
                n[axis] = side; u[(axis + 1) % 3] = h[(axis + 1) % 3]; v[(axis + 2) % 3] = h[(axis + 2) % 3]
                let m = c + n * h
                fan([m - u - v, m + u - v, m + u + v, m - u + v], normal: n)
            }
        }
    }

    /// Rounded plate lying on z, front face at `depth + bevel`.
    mutating func plate(_ w: Float, _ h: Float, radius: Float, depth: Float, bevel: Float = 0, at c: P3 = .zero) {
        func ring(_ inset: Float, _ z: Float) -> [P3] {
            let r = max(radius - inset, 0.0005), x = w / 2 - inset - r, y = h / 2 - inset - r
            var points: [P3] = []
            for (k, corner) in [SIMD2(x, y), SIMD2(-x, y), SIMD2(-x, -y), SIMD2(x, -y)].enumerated() {
                for i in 0...6 {
                    let a = (Float(k) + Float(i) / 6) * .pi / 2
                    points.append(c + P3(corner.x + cos(a) * r, corner.y + sin(a) * r, z))
                }
            }
            return points + [points[0]]
        }
        var rows = [ring(0, 0), ring(0, depth)]
        if bevel > 0 {
            for i in 1...4 {
                let a = Float(i) / 4 * .pi / 2
                rows.append(ring(bevel * (1 - cos(a)), depth + bevel * sin(a)))
            }
        }
        grid(rows, closed: true)
        fan(Array(rows[rows.count - 1].dropLast()), normal: P3(0, 0, 1))
    }

    static func quad(_ w: Float, _ h: Float, at c: P3 = .zero) -> Shape3D {
        var shape = Shape3D()
        let a = c + P3(-w / 2, -h / 2, 0), b = c + P3(w / 2, -h / 2, 0), d = c + P3(-w / 2, h / 2, 0), e = c + P3(w / 2, h / 2, 0)
        let n = P3(0, 0, 1)
        shape.triangle(a, b, e, normals: (n, n, n), uvs: (.init(0, 1), .init(1, 1), .init(1, 0)))
        shape.triangle(a, e, d, normals: (n, n, n), uvs: (.init(0, 1), .init(1, 0), .init(0, 0)))
        return shape
    }

    static func floor(_ w: Float, _ d: Float, at c: P3) -> Shape3D {
        var shape = Shape3D()
        shape.transform = .translate(c) * .rotate(x: -.pi / 2)
        shape.vertices = []
        let q = quad(w, d).vertices
        for i in stride(from: 0, to: q.count, by: 3) {
            func p(_ v: Vertex) -> P3 { P3(v.position.x, v.position.y, v.position.z) }
            func t(_ v: Vertex) -> SIMD2<Float> { SIMD2(v.uv.x, v.uv.y) }
            let n = P3(0, 0, 1)
            shape.triangle(p(q[i]), p(q[i + 1]), p(q[i + 2]), normals: (n, n, n), uvs: (t(q[i]), t(q[i + 1]), t(q[i + 2])))
        }
        return shape
    }

    /// A coin around the y axis. Faces carry texture coordinates, the rim has none.
    static func coin(radius r: Float, height: Float) -> Shape3D {
        var shape = Shape3D()
        let n = 30, h = height / 2, none = SIMD2<Float>(-1, -1)
        func rim(_ i: Int) -> P3 { let a = Float(i) / Float(n) * 2 * .pi; return P3(cos(a), 0, sin(a)) }
        for i in 0..<n {
            let a = rim(i), b = rim(i + 1), up = P3(0, h, 0)
            shape.triangle(a * r - up, b * r - up, b * r + up, normals: (a, b, b), uvs: (none, none, none))
            shape.triangle(a * r - up, b * r + up, a * r + up, normals: (a, b, a), uvs: (none, none, none))
            for side in [Float(1), -1] {
                func uv(_ p: P3) -> SIMD2<Float> { SIMD2(p.x, p.z) * 0.5 + 0.5 }
                let m = P3(0, side, 0)
                shape.triangle(up * side, a * r + up * side, b * r + up * side, normals: (m, m, m), uvs: (.init(0.5, 0.5), uv(a), uv(b)))
            }
        }
        return shape
    }
}

/// Dimensions and shell of the counter printer.
enum PrinterBody {
    static let width: Float = 3.86, front: Float = 1.5, back: Float = -2.1
    static let mouth = P3(0, 1.96, 0.36), mouthHalf: Float = 1.53
    static let key = P3(0.71, 0.6, front + 0.004)

    private static let profile: [(z: Float, y: Float)] = [(1.5, 2.02), (0.45, 2.26), (0.15, 2.31), (-0.55, 2.5), (-2.1, 2.5)]
    static func top(_ z: Float) -> Float {
        for i in 1..<profile.count where z >= profile[i].z {
            let a = profile[i - 1], b = profile[i]
            return b.y + (a.y - b.y) * (z - b.z) / (a.z - b.z)
        }
        return 2.5
    }

    private static let bevel: Float = 0.09
    private static func rounding(_ z: Float, _ f: Float, _ b: Float) -> Float {
        let inFront = z - (front - f), behind = back + b - z
        if inFront > 0 { return f - sqrt(max(0, f * f - inFront * inFront)) }
        return behind > 0 ? b - sqrt(max(0, b * b - behind * behind)) : 0
    }
    private static func arc(_ x: Float, _ y: Float, _ from: Float, _ to: Float) -> [SIMD2<Float>] {
        (0...6).map { let a = from + (to - from) * Float($0) / 6; return SIMD2(x + cos(a) * bevel, y + sin(a) * bevel) }
    }
    private static func section(_ z: Float) -> [SIMD2<Float>] {
        let w = width / 2 - rounding(z, 0.44, 0.3), h = top(z) - rounding(z, 0.13, 0.13)
        return [SIMD2(-w, 0.05), SIMD2(-w, h - bevel)] + arc(-w + bevel, h - bevel, .pi, .pi / 2)
            + arc(w - bevel, h - bevel, .pi / 2, 0) + [SIMD2(w, h - bevel), SIMD2(w, 0.05)]
    }

    static let shell: Shape3D = {
        var s = Shape3D()
        let nose = (0...14).map { i in front - 0.44 + 0.44 * sin(Float(14 - i) / 14 * .pi / 2) }
        let tail = (0...14).map { i in back + 0.3 - 0.3 * sin(Float(i) / 14 * .pi / 2) }
        s.loft(nose + [0.8, 0.475]) { section($0) }
        s.loft([0.15, -0.2, -0.5, -0.6, -1.2] + tail) { section($0) }
        for side in [Float(-1), 1] {
            s.loft([0.445, 0.3, 0.15]) { z in
                let h = top(z), w = width / 2
                return ([SIMD2(mouthHalf, 0.05), SIMD2(mouthHalf, h)] + arc(w - bevel, h - bevel, .pi / 2, 0) + [SIMD2(w, 0.05)])
                    .map { SIMD2($0.x * side, $0.y) }
            }
        }
        s.transform = lever * .rotate(z: 0.16)
        s.plate(0.58, 0.17, radius: 0.075, depth: 0.13, bevel: 0.035, at: P3(0.06, 0.02, 0.02))
        return s
    }()

    private static let lever = float4x4.translate(P3(width / 2 - 0.02, 1.98, 0.06)) * .rotate(y: .pi / 2)

    static let shadowGaps: Shape3D = {
        var s = Shape3D()
        s.box(P3(width - 0.05, 2.1, 0.05), at: P3(0, 1.08, 0.46))
        s.box(P3(mouthHalf * 2, 1.7, 0.34), at: P3(0, 0.95, 0.3))
        s.box(P3(width - 0.3, 0.08, 3.2), at: P3(0, 0.04, -0.3))
        for side in [Float(-1), 1] { s.box(P3(0.012, 0.022, 1.9), at: P3(side * width / 2, 1.66, -0.84)) }
        s.plate(2.98, 0.1, radius: 0.045, depth: 0.01, at: P3(0, 0.2, front - 0.004))
        s.plate(3.04, 0.74, radius: 0.09, depth: 0.012, bevel: 0.006, at: P3(0, 1.2, front - 0.004))
        s.plate(1.56, 0.44, radius: 0.07, depth: 0.006, at: P3(key.x, key.y, front + 0.001))
        s.transform = lever
        s.plate(0.74, 0.34, radius: 0.13, depth: 0.03, bevel: 0.01, at: P3(0.1, -0.06, 0))
        return s
    }()

    static let cutter: Shape3D = {
        var s = Shape3D()
        let n = 56, w = mouthHalf * 2 / Float(n), y: Float = 2.215, z: Float = 0.449
        for i in 0..<n {
            let x = -mouthHalf + Float(i) * w
            s.triangle(P3(x, y + 0.05, z), P3(x + w, y + 0.05, z), P3(x + w / 2, y + 0.085, z))
        }
        s.box(P3(mouthHalf * 2, 0.05, 0.012), at: P3(0, y + 0.025, z - 0.006))
        return s
    }()

    static let keycap: Shape3D = {
        var s = Shape3D()
        s.plate(1.52, 0.4, radius: 0.055, depth: 0.02, bevel: 0.008)
        return s
    }()
}

extension float4x4 {
    static func translate(_ t: P3) -> float4x4 {
        float4x4(SIMD4(1, 0, 0, 0), SIMD4(0, 1, 0, 0), SIMD4(0, 0, 1, 0), SIMD4(t, 1))
    }
    static func scale(_ s: P3) -> float4x4 { float4x4(diagonal: SIMD4(s, 1)) }
    static func rotate(x a: Float) -> float4x4 {
        float4x4(SIMD4(1, 0, 0, 0), SIMD4(0, cos(a), sin(a), 0), SIMD4(0, -sin(a), cos(a), 0), SIMD4(0, 0, 0, 1))
    }
    static func rotate(y a: Float) -> float4x4 {
        float4x4(SIMD4(cos(a), 0, -sin(a), 0), SIMD4(0, 1, 0, 0), SIMD4(sin(a), 0, cos(a), 0), SIMD4(0, 0, 0, 1))
    }
    static func rotate(z a: Float) -> float4x4 {
        float4x4(SIMD4(cos(a), sin(a), 0, 0), SIMD4(-sin(a), cos(a), 0, 0), SIMD4(0, 0, 1, 0), SIMD4(0, 0, 0, 1))
    }
    static func look(from eye: P3, at target: P3) -> float4x4 {
        let z = simd_normalize(eye - target), x = simd_normalize(simd_cross(P3(0, 1, 0), z)), y = simd_cross(z, x)
        return float4x4(SIMD4(x.x, y.x, z.x, 0), SIMD4(x.y, y.y, z.y, 0), SIMD4(x.z, y.z, z.z, 0),
                        SIMD4(-simd_dot(x, eye), -simd_dot(y, eye), -simd_dot(z, eye), 1))
    }
    static func perspective(fov: Float, aspect: Float, near: Float, far: Float) -> float4x4 {
        let y = 1 / tan(fov / 2), k = far / (near - far)
        return float4x4(SIMD4(y / aspect, 0, 0, 0), SIMD4(0, y, 0, 0), SIMD4(0, 0, k, -1), SIMD4(0, 0, k * near, 0))
    }
    static func orthographic(left l: Float, right r: Float, bottom b: Float, top t: Float, near n: Float, far f: Float) -> float4x4 {
        float4x4(SIMD4(2 / (r - l), 0, 0, 0), SIMD4(0, 2 / (t - b), 0, 0), SIMD4(0, 0, 1 / (n - f), 0),
                 SIMD4(-(r + l) / (r - l), -(t + b) / (t - b), n / (n - f), 1))
    }
}
