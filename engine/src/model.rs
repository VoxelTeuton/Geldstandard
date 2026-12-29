//! GLB input for the game's Blender exports. Bake static subtrees and material
//! boundaries together; only independently animated parts need separate draws.
use glam::{Mat4, Quat, Vec3, Vec4};
use gltf::animation::util::ReadOutputs;
use std::collections::BTreeMap;

#[repr(C)]
#[derive(Clone, Copy, bytemuck::Pod, bytemuck::Zeroable)]
pub struct Vertex {
    pub p: [f32; 3],
    pub n: [f32; 3],
    pub uv: [f32; 2],
    pub color: [f32; 4],
    pub surface: [f32; 4],
}

#[derive(Default)]
pub struct Mesh {
    pub vertices: Vec<Vertex>,
    pub indices: Vec<u32>,
    pub shapes: Vec<[[f32; 3]; 4]>,
}

impl Mesh {
    fn push(&mut self, p: Vec3, n: Vec3) {
        self.vertices.push(Vertex {
            p: p.to_array(),
            n: n.to_array(),
            uv: [0.; 2],
            color: [1.; 4],
            surface: [0.; 4],
        });
    }
    pub fn primitive(kind: i32, slices: usize, stacks: usize) -> Self {
        let mut m = Self::default();
        if kind == 2 {
            for axis in [Vec3::X, Vec3::Y, Vec3::Z] {
                for sign in [-1., 1.] {
                    let n = axis * sign;
                    let a = Vec3::new(axis.y, axis.z, axis.x);
                    let b = n.cross(a);
                    let k = m.vertices.len() as u32;
                    for p in [n - a - b, n + a - b, n + a + b, n - a + b] {
                        m.push(p * 0.5, n);
                    }
                    m.indices.extend([k, k + 1, k + 2, k, k + 2, k + 3]);
                }
            }
        } else {
            use std::f32::consts::{PI, TAU};
            let rows = if kind == 3 { 5 } else { stacks };
            for j in 0..=rows {
                let (y, r) = (-PI / 2. + PI * j as f32 / rows as f32).sin_cos();
                for i in 0..slices {
                    let (z, x) = (TAU * i as f32 / slices as f32).sin_cos();
                    let radial = Vec3::new(x, 0., z);
                    if kind == 3 {
                        let up = if j < 3 { -Vec3::Y } else { Vec3::Y };
                        m.push(
                            up * 0.5 + if j == 0 || j == 5 { Vec3::ZERO } else { radial },
                            if j == 2 || j == 3 { radial } else { up },
                        );
                    } else {
                        let n = radial * r + Vec3::Y * y;
                        m.push(n, n);
                    }
                    if j > 0 && !(kind == 3 && j % 2 == 0) {
                        let a = ((j - 1) * slices + i) as u32;
                        let b = ((j - 1) * slices + (i + 1) % slices) as u32;
                        let d = slices as u32;
                        m.indices.extend([a, a + d, b, b, a + d, b + d]);
                    }
                }
            }
        }
        m
    }
}

#[derive(Clone, Copy)]
struct Pose {
    p: Vec3,
    q: Quat,
    s: Vec3,
    weights: Vec4,
}
enum Keys {
    Position(Vec<Vec3>),
    Scale(Vec<Vec3>),
    Rotation(Vec<Quat>),
    Weights(Vec<Vec4>),
}
struct Track {
    index: usize,
    times: Vec<f32>,
    keys: Keys,
}
impl Track {
    fn sample(&self, t: f32, pose: &mut Pose) {
        let b = self
            .times
            .partition_point(|&v| v < t)
            .min(self.times.len() - 1);
        let a = b.saturating_sub(1);
        let f = if b == a {
            0.
        } else {
            ((t - self.times[a]) / (self.times[b] - self.times[a])).clamp(0., 1.)
        };
        match &self.keys {
            Keys::Position(v) => pose.p = v[a].lerp(v[b], f),
            Keys::Scale(v) => pose.s = v[a].lerp(v[b], f),
            Keys::Rotation(v) => pose.q = v[a].slerp(v[b], f),
            Keys::Weights(v) => pose.weights = v[a].lerp(v[b], f),
        }
    }
}

#[derive(Default)]
pub struct Rig {
    initial: Vec<Pose>,
    poses: Vec<Pose>,
    tracks: Vec<Track>,
    order: Vec<(usize, Option<usize>)>,
    matrices: Vec<Mat4>,
    turret: Option<usize>,
    pub duration: f32,
}
impl Rig {
    pub fn sample(&mut self, t: f32, yaw: f32) {
        self.poses.clone_from(&self.initial);
        for track in &self.tracks {
            track.sample(t, &mut self.poses[track.index]);
        }
        if let Some(i) = self.turret {
            self.poses[i].q = Quat::from_rotation_y(yaw.to_radians());
        }
        for &(i, parent) in &self.order {
            let pose = self.poses[i];
            let local = Mat4::from_scale_rotation_translation(pose.s, pose.q, pose.p);
            self.matrices[i] = parent.map_or(local, |p| self.matrices[p] * local);
        }
    }
    pub fn part(&self, i: Option<usize>) -> (Mat4, Vec4) {
        i.map_or((Mat4::IDENTITY, Vec4::ZERO), |j| {
            (self.matrices[j], self.poses[j].weights)
        })
    }
}

pub type Parts = BTreeMap<(Option<usize>, bool), Mesh>;

fn surface(name: &str, role: i32) -> (f32, f32) {
    let player = name == "Spielerfarbe"
        || role == 1 && matches!(name, "Indigo" | "Zinnober" | "Eisen")
        || role == 2 && name == "Militaer";
    let mode = if player {
        1.
    } else {
        match name {
            "Glas" | "Bank_Glas" | "Fenster" => 2.,
            "Licht" => 3.,
            _ => 0.,
        }
    };
    let charred = match name {
        "Granit" | "Beton" | "Fels" | "Erz" | "Lehmschicht" | "Kalk" | "Bank_Kalkstein" => 1.,
        "Dach" | "Ziegelrot" | "Tonrot" | "Lehm" | "Kupfer" => 2.,
        "Metall" | "Baustahl" | "Stahlblech" | "Erzkante" | "Eisenerz" => 3.,
        "Holz" | "Eiche" | "Holzschnitt" | "Eichenholz" => 4.,
        _ => 5.,
    };
    (mode, charred)
}

pub fn decode(bytes: &[u8], role: i32) -> Result<(Rig, Parts), String> {
    let gltf = gltf::Gltf::from_slice(bytes).map_err(|e| e.to_string())?;
    let data = gltf.blob.as_deref().ok_or("GLB without binary chunk")?;
    if gltf
        .buffers()
        .any(|b| b.index() != 0 || b.length() > data.len())
    {
        return Err("invalid buffer".into());
    }
    let mut rig = Rig::default();
    for node in gltf.nodes() {
        let (p, q, s) = node.transform().decomposed();
        if node.name() == Some("Panzerturm") {
            rig.turret = Some(node.index());
        }
        rig.initial.push(Pose {
            p: p.into(),
            q: Quat::from_array(q).normalize(),
            s: s.into(),
            weights: Vec4::ZERO,
        });
    }
    rig.matrices.resize(rig.initial.len(), Mat4::IDENTITY);
    let mut dynamic = vec![false; rig.initial.len()];
    if let Some(i) = rig.turret {
        dynamic[i] = true;
    }
    if let Some(clip) = gltf.animations().next() {
        for channel in clip.channels() {
            if channel.sampler().interpolation() != gltf::animation::Interpolation::Linear {
                return Err("unsupported animation".into());
            }
            let index = channel.target().node().index();
            dynamic[index] = true;
            let reader = channel.reader(|_| Some(data));
            let times: Vec<_> = reader.read_inputs().ok_or("missing times")?.collect();
            rig.duration = rig.duration.max(*times.last().ok_or("empty animation")?);
            let keys = match reader.read_outputs().ok_or("missing keys")? {
                ReadOutputs::Translations(v) if v.len() == times.len() => {
                    Keys::Position(v.map(Vec3::from_array).collect())
                }
                ReadOutputs::Scales(v) if v.len() == times.len() => {
                    Keys::Scale(v.map(Vec3::from_array).collect())
                }
                ReadOutputs::Rotations(v) if v.clone().into_f32().len() == times.len() => {
                    Keys::Rotation(
                        v.into_f32()
                            .map(|q| Quat::from_array(q).normalize())
                            .collect(),
                    )
                }
                ReadOutputs::MorphTargetWeights(v) => {
                    let values: Vec<_> = v.into_f32().collect();
                    if values.len() != times.len() * 4 {
                        return Err("expected four morph targets".into());
                    }
                    Keys::Weights(values.chunks_exact(4).map(Vec4::from_slice).collect())
                }
                _ => return Err("key count mismatch".into()),
            };
            rig.tracks.push(Track { index, times, keys });
        }
    }
    let scene = gltf
        .default_scene()
        .or_else(|| gltf.scenes().next())
        .ok_or("no scene")?;
    let mut todo: Vec<_> = scene.nodes().map(|n| (n, None)).collect();
    let mut seen = vec![false; dynamic.len()];
    while let Some((n, parent)) = todo.pop() {
        let i = n.index();
        if std::mem::replace(&mut seen[i], true) {
            return Err("duplicate node".into());
        }
        if let Some(p) = parent {
            dynamic[i] |= dynamic[p];
        }
        rig.order.push((i, parent));
        todo.extend(n.children().map(|child| (child, Some(i))));
    }
    rig.sample(0., 0.);
    let mut parts = Parts::default();
    for node in gltf.nodes().filter(|n| seen[n.index()]) {
        let Some(mesh) = node.mesh() else { continue };
        let index = dynamic[node.index()].then_some(node.index());
        let local = if index.is_none() {
            rig.matrices[node.index()]
        } else {
            Mat4::IDENTITY
        };
        let normal = local.inverse().transpose();
        for prim in mesh.primitives() {
            let material = prim.material();
            let transparent = material.alpha_mode() == gltf::material::AlphaMode::Blend;
            let part = parts.entry((index, transparent)).or_default();
            let pbr = material.pbr_metallic_roughness();
            let (mode, coal) = surface(material.name().unwrap_or(""), role);
            let color = Vec4::from_array(pbr.base_color_factor());
            let emission = Vec3::from_array(material.emissive_factor())
                * material.emissive_strength().unwrap_or(1.);
            let reader = prim.reader(|_| Some(data));
            let base = part.vertices.len() as u32;
            let mut colors = reader.read_colors(0).map(|c| c.into_rgba_f32());
            let positions = reader.read_positions().ok_or("positions")?;
            let count = positions.len();
            for (p, n) in positions.zip(reader.read_normals().ok_or("normals")?) {
                let vertex = colors
                    .as_mut()
                    .and_then(Iterator::next)
                    .map_or(Vec4::ONE, Vec4::from_array);
                part.vertices.push(Vertex {
                    p: local.transform_point3(p.into()).into(),
                    n: normal
                        .transform_vector3(n.into())
                        .normalize_or_zero()
                        .into(),
                    uv: [pbr.metallic_factor(), pbr.roughness_factor()],
                    color: (color * vertex).into(),
                    surface: [mode, coal, emission.max_element(), 0.],
                });
            }
            if part.vertices.len() != base as usize + count {
                return Err("normal count".into());
            }
            for (i, (positions, _, _)) in reader.read_morph_targets().enumerate() {
                if i >= 4 {
                    return Err("too many morphs".into());
                }
                part.shapes.resize(part.vertices.len(), [[0.; 3]; 4]);
                for (target, p) in part.shapes[base as usize..]
                    .iter_mut()
                    .zip(positions.ok_or("morph")?)
                {
                    target[i] = p;
                }
            }
            if let Some(ii) = reader.read_indices() {
                for i in ii.into_u32() {
                    if i as usize >= count {
                        return Err("index out of range".into());
                    }
                    part.indices.push(base + i);
                }
            } else {
                part.indices.extend(base..base + count as u32);
            }
        }
    }
    for m in parts.values_mut() {
        if !m.shapes.is_empty() {
            m.shapes.resize(m.vertices.len(), [[0.; 3]; 4]);
        }
    }
    Ok((rig, parts))
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn all_game_models() {
        let mut total = 0;
        let mut animated = 0;
        let mut morph = 0;
        for dir in [
            "../assets/3d/spielbrett/glb",
            "../apps/android/src/main/assets/ereignisse",
            "../apps/android/src/main/assets/tutorial",
        ] {
            for f in std::fs::read_dir(dir).unwrap().flatten() {
                let path = f.path();
                if path.extension().is_some_and(|x| x == "glb") {
                    let (mut rig, parts) = decode(&std::fs::read(&path).unwrap(), 0)
                        .unwrap_or_else(|e| panic!("{path:?}: {e}"));
                    assert!(!parts.is_empty());
                    for t in [0., rig.duration * 0.51, rig.duration] {
                        rig.sample(t, 35.);
                        for ((index, _), m) in &parts {
                            assert!(rig.part(*index).0.is_finite(), "{path:?}");
                            assert!(!m.indices.is_empty() && m.indices.len() % 3 == 0);
                            assert!(m.vertices.iter().all(|v| Vec3::from_array(v.p).is_finite()));
                        }
                    }
                    total += 1;
                    animated += usize::from(rig.duration > 0.);
                    morph += usize::from(parts.values().any(|m| !m.shapes.is_empty()));
                }
            }
        }
        eprintln!("{total} models, {animated} animated, {morph} with morph targets");
        assert!(total >= 270 && animated >= 134 && morph >= 8);
    }
}
