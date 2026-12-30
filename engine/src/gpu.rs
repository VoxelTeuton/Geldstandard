//! All GL names are local to the current EGL context and its render thread.
use crate::{
    model::{self, Mesh, Rig},
    particles,
    scene::{Frustum, Scene, Update},
};
use glam::{Mat4, Vec3};
use glow::{self as gl, HasContext};
use std::collections::{BTreeMap, HashMap};
type Result<T> = std::result::Result<T, String>;
const SHADOW: i32 = 10;
const PATH: i32 = 8;
// One persistent depth atlas: sunlight above two rows of four lamp tiles.
const SIZE: i32 = 1024;
const TILE: i32 = SIZE / 4;
const MOBILE_TILE: i32 = 128;

struct Program {
    handle: gl::Program,
    locations: HashMap<&'static str, gl::UniformLocation>,
}
impl Program {
    unsafe fn compile(g: &gl::Context, kind: i32) -> Result<Self> {
        let header = format!(
            "#version 300 es\n#define KIND {kind}\nprecision highp float;\nprecision highp int;\n"
        );
        let vert = if kind == PATH {
            include_str!("shaders/path.vert")
        } else {
            include_str!("shaders/scene.vert")
        };
        let common = if kind == PATH {
            ""
        } else {
            include_str!("shaders/scene.frag")
        };
        let frag = match kind {
            3 => include_str!("shaders/wasser.frag"),
            4 => include_str!("shaders/sparwasser.frag"),
            5 => include_str!("shaders/kugelmeer.frag"),
            6 => include_str!("shaders/brandung.frag"),
            7 => include_str!("shaders/flut.frag"),
            PATH => include_str!("shaders/path.frag"),
            _ => "",
        };
        let handle = g.create_program()?;
        for (stage, source) in [
            (gl::VERTEX_SHADER, header.clone() + vert),
            (gl::FRAGMENT_SHADER, header + common + frag),
        ] {
            let shader = g.create_shader(stage)?;
            g.shader_source(shader, &source);
            g.compile_shader(shader);
            if !g.get_shader_compile_status(shader) {
                return Err(format!("shader {kind}: {}", g.get_shader_info_log(shader)));
            }
            g.attach_shader(handle, shader);
            g.delete_shader(shader);
        }
        g.link_program(handle);
        if !g.get_program_link_status(handle) {
            return Err(g.get_program_info_log(handle));
        }
        let locations = [
            "vp",
            "eye",
            "resolution",
            "sun",
            "fill",
            "daylight",
            "clock",
            "shadowVP",
            "spotVP",
            "spots",
            "lamp",
            "beam",
        ]
        .into_iter()
        .filter_map(|s| g.get_uniform_location(handle, s).map(|p| (s, p)))
        .collect();
        Ok(Self { handle, locations })
    }
    unsafe fn bind(&self, g: &gl::Context, f: &Frame, depth: Option<&[f32; 16]>) {
        g.use_program(Some(self.handle));
        let u = |s| self.locations.get(s);
        if let Some(matrix) = depth {
            g.uniform_matrix_4_f32_slice(u("vp"), false, matrix);
            return;
        }
        g.uniform_matrix_4_f32_slice(u("vp"), false, &f.args[..16]);
        g.uniform_matrix_4_f32_slice(u("shadowVP"), false, &f.shadow);
        g.uniform_3_f32_slice(u("eye"), &f.args[16..19]);
        // Screen-space paths use the full layout size even when the board
        // buffer is temporarily smaller during a mobile gesture.
        let scale = f.args[23].max(1.);
        g.uniform_2_f32(u("resolution"), f.args[20] * scale, f.args[21] * scale);
        for (name, start) in [("sun", 28), ("fill", 32), ("daylight", 36), ("clock", 40)] {
            g.uniform_4_f32_slice(u(name), &f.args[start..start + 4]);
        }
        g.uniform_1_i32(u("spots"), f.spots as i32);
        if f.spots > 0 {
            if f.args[39] != 0. {
                g.uniform_matrix_4_f32_slice(
                    u("spotVP"),
                    false,
                    bytemuck::cast_slice(&f.spot_vp[..f.spots]),
                );
            }
            g.uniform_4_f32_slice(u("lamp"), &f.lamps[..f.spots * 4]);
            g.uniform_4_f32_slice(u("beam"), &f.beams[..f.spots * 4]);
        }
    }
}

struct Frame {
    args: [f32; 48],
    shadow: [f32; 16],
    spots: usize,
    spot_vp: [[f32; 16]; 8],
    lamps: [f32; 32],
    beams: [f32; 32],
}
impl Frame {
    fn sun_matrix(args: &[f32; 48]) -> Mat4 {
        if args[39] <= 0. {
            return Mat4::IDENTITY;
        }
        let dir = Vec3::from_slice(&args[28..]).normalize_or(Vec3::Y);
        let target = Vec3::from_slice(&args[44..]);
        let radius = args[47].clamp(2., 2000.);
        let view = Mat4::look_at_rh(
            target + dir * radius * 2.,
            target,
            if dir.y.abs() > 0.97 { Vec3::Z } else { Vec3::Y },
        );
        Mat4::orthographic_rh_gl(-radius, radius, -radius, radius, 0.01, radius * 4.) * view
    }
    fn new(args: [f32; 48]) -> Self {
        Self {
            args,
            shadow: Self::sun_matrix(&args).to_cols_array(),
            spots: 0,
            spot_vp: [[0.; 16]; 8],
            lamps: [0.; 32],
            beams: [0.; 32],
        }
    }
    fn spot(&mut self, world: Mat4, options: [f32; 4]) {
        if self.spots >= 8 {
            return;
        }
        let i = self.spots * 4;
        self.spots += 1;
        self.lamps[i..i + 4]
            .copy_from_slice(&world.w_axis.truncate().extend(options[0]).to_array());
        let d = (world.x_axis - world.y_axis * 0.25)
            .truncate()
            .normalize_or_zero();
        self.beams[i..i + 4].copy_from_slice(&d.extend(options[1]).to_array());
        if self.args[39] != 0. {
            let origin = world.w_axis.truncate();
            let proj = Mat4::perspective_rh_gl(0.39, 1., 0.035, options[0]);
            self.spot_vp[self.spots - 1] =
                (proj * Mat4::look_at_rh(origin, origin + d, Vec3::Y)).to_cols_array();
        }
    }
}

struct Shadow {
    sun: bool,
    target: gl::Framebuffer,
    texture: gl::Texture,
}
impl Shadow {
    unsafe fn new(g: &gl::Context, sun: bool) -> Result<Self> {
        let target = g.create_framebuffer()?;
        let texture = g.create_texture()?;
        let t = gl::TEXTURE_2D;
        g.bind_texture(t, Some(texture));
        let (width, height) = if sun {
            (SIZE, SIZE + TILE * 2)
        } else {
            (MOBILE_TILE * 4, MOBILE_TILE * 2)
        };
        g.tex_storage_2d(t, 1, gl::DEPTH_COMPONENT24, width, height);
        for (key, value) in [
            (gl::TEXTURE_COMPARE_MODE, gl::COMPARE_REF_TO_TEXTURE),
            (gl::TEXTURE_MIN_FILTER, gl::LINEAR),
            (gl::TEXTURE_MAG_FILTER, gl::LINEAR),
            (gl::TEXTURE_WRAP_S, gl::CLAMP_TO_EDGE),
            (gl::TEXTURE_WRAP_T, gl::CLAMP_TO_EDGE),
        ] {
            g.tex_parameter_i32(t, key, value as i32);
        }
        g.bind_framebuffer(gl::FRAMEBUFFER, Some(target));
        g.framebuffer_texture_2d(gl::FRAMEBUFFER, gl::DEPTH_ATTACHMENT, t, Some(texture), 0);
        g.draw_buffers(&[gl::NONE]);
        g.read_buffer(gl::NONE);
        if g.check_framebuffer_status(gl::FRAMEBUFFER) != gl::FRAMEBUFFER_COMPLETE {
            return Err("shadow framebuffer".into());
        }
        g.bind_framebuffer(gl::FRAMEBUFFER, None);
        Ok(Self {
            sun,
            target,
            texture,
        })
    }
}

#[repr(C)]
#[derive(Clone, Copy, bytemuck::Pod, bytemuck::Zeroable)]
struct Instance {
    matrix: [f32; 16],
    tint: [f32; 4],
    options: [f32; 4],
    weights: [f32; 4],
}
struct Part {
    node: Option<usize>,
    blend: bool,
    center: Vec3,
    radius: f32,
    vao: gl::VertexArray,
    stream_offset: Option<i32>,
    buffers: Vec<gl::Buffer>,
    count: i32,
    index_type: u32,
}
unsafe fn attr(g: &gl::Context, i: u32, n: i32, stride: i32, offset: i32) {
    g.enable_vertex_attrib_array(i);
    g.vertex_attrib_pointer_f32(i, n, gl::FLOAT, false, stride, offset);
}
impl Part {
    unsafe fn upload(
        g: &gl::Context,
        m: Mesh,
        node: Option<usize>,
        blend: bool,
        raw: Option<&[u8]>,
    ) -> Result<Self> {
        let vao = g.create_vertex_array()?;
        g.bind_vertex_array(Some(vao));
        let mut buffers = Vec::new();
        let mut buffer = |target, data: &[u8]| -> Result<()> {
            let b = g.create_buffer()?;
            buffers.push(b);
            g.bind_buffer(target, Some(b));
            g.buffer_data_u8_slice(target, data, gl::STATIC_DRAW);
            Ok(())
        };
        let (center, radius) = if let Some(paths) = raw.filter(|_| blend) {
            buffer(gl::ARRAY_BUFFER, paths)?;
            attr(g, 0, 3, 48, 0);
            attr(g, 1, 4, 48, 12);
            attr(g, 2, 4, 48, 28);
            g.enable_vertex_attrib_array(3);
            g.vertex_attrib_pointer_f32(3, 4, gl::UNSIGNED_BYTE, true, 48, 44);
            (Vec3::ZERO, f32::INFINITY)
        } else if let Some(data) = raw {
            // Terrain already arrives packed. Avoid a second CPU copy and leave
            // model-only color and surface attributes out of its GPU buffers.
            let mut min = Vec3::splat(f32::INFINITY);
            let mut max = -min;
            for bytes in data.chunks_exact(32) {
                let v: [f32; 3] = bytemuck::pod_read_unaligned(&bytes[..12]);
                min = min.min(v.into());
                max = max.max(v.into());
            }
            buffer(gl::ARRAY_BUFFER, data)?;
            attr(g, 0, 3, 32, 0);
            attr(g, 1, 3, 32, 12);
            attr(g, 2, 2, 32, 24);
            ((min + max) * 0.5, (max - min).length() * 0.5)
        } else {
            if m.vertices.is_empty() || m.indices.iter().any(|&i| i as usize >= m.vertices.len()) {
                return Err("invalid mesh".into());
            }
            let mut min = Vec3::splat(f32::INFINITY);
            let mut max = -min;
            for v in &m.vertices {
                let p = Vec3::from_array(v.p);
                min = min.min(p);
                max = max.max(p);
            }
            buffer(gl::ARRAY_BUFFER, bytemuck::cast_slice(&m.vertices))?;
            for (i, n, offset) in [(0, 3, 0), (1, 3, 12), (2, 2, 24), (3, 4, 32), (4, 4, 48)] {
                attr(g, i, n, 64, offset);
            }
            if !m.shapes.is_empty() {
                buffer(gl::ARRAY_BUFFER, bytemuck::cast_slice(&m.shapes))?;
                for i in 0..4 {
                    attr(g, i + 12, 3, 48, i as i32 * 12);
                }
            }
            ((min + max) * 0.5, (max - min).length() * 0.5)
        };
        let short = m.indices.iter().all(|i| *i <= 65535);
        if short {
            let small: Vec<u16> = m.indices.iter().map(|&i| i as u16).collect();
            buffer(gl::ELEMENT_ARRAY_BUFFER, bytemuck::cast_slice(&small))?;
        } else {
            buffer(gl::ELEMENT_ARRAY_BUFFER, bytemuck::cast_slice(&m.indices))?;
        }
        for i in 5..12 {
            g.enable_vertex_attrib_array(i);
            g.vertex_attrib_divisor(i, 1);
        }
        g.bind_vertex_array(None);
        Ok(Self {
            node,
            blend,
            center,
            radius,
            vao,
            stream_offset: None,
            buffers,
            count: m.indices.len() as i32,
            index_type: if short {
                gl::UNSIGNED_SHORT
            } else {
                gl::UNSIGNED_INT
            },
        })
    }
    unsafe fn destroy(self, g: &gl::Context) {
        g.delete_vertex_array(self.vao);
        for b in self.buffers {
            g.delete_buffer(b);
        }
    }
}

struct Asset {
    sampled: Option<(f32, f32)>,
    rig: Rig,
    parts: Vec<Part>,
}
#[derive(PartialOrd, Ord, PartialEq, Eq, Clone, Copy)]
struct Key {
    pass: u8,
    shader: i32,
    asset: i32,
    part: usize,
    cast: bool,
}
#[derive(Default)]
struct Batch {
    data: Vec<Instance>,
    offset: i32,
}
pub struct Renderer {
    pub gl: gl::Context,
    _lib: libloading::Library,
    scene: Scene,
    assets: HashMap<i32, Asset>,
    programs: HashMap<i32, Program>,
    shadow: Option<Shadow>,
    stream: gl::Buffer,
    batches: BTreeMap<Key, Batch>,
    instances: Vec<Instance>,
    static_vp: Option<[f32; 16]>,
    visibility: Vec<(Vec3, f32, bool)>,
    cached_sun: Option<[f32; 16]>,
}
impl Renderer {
    /// Caller owns a current GLES 3 context for this thread until close.
    pub unsafe fn new() -> Result<Self> {
        let lib = libloading::Library::new(if cfg!(target_os = "android") {
            "libGLESv3.so"
        } else {
            "libGLESv2.so.2"
        })
        .map_err(|e| e.to_string())?;
        let gl = gl::Context::from_loader_function(|s| {
            lib.get::<*const std::ffi::c_void>(s.as_bytes())
                .map_or(std::ptr::null(), |p| *p)
        });
        let stream = gl.create_buffer()?;
        gl.enable(gl::DEPTH_TEST);
        gl.depth_func(gl::LEQUAL);
        Ok(Self {
            gl,
            _lib: lib,
            stream,
            scene: Scene::default(),
            assets: HashMap::new(),
            programs: HashMap::new(),
            shadow: None,
            batches: BTreeMap::new(),
            instances: Vec::new(),
            static_vp: None,
            visibility: Vec::new(),
            cached_sun: None,
        })
    }
    pub unsafe fn upload(
        &mut self,
        id: i32,
        kind: i32,
        a: i32,
        b: i32,
        data: &[u8],
        indices: Vec<u32>,
    ) -> Result<()> {
        let g = &self.gl;
        self.static_vp = None;
        if let Some(old) = self.assets.remove(&id) {
            for p in old.parts {
                p.destroy(g)
            }
        }
        if kind < 0 {
            self.batches.retain(|k, _| k.asset != id);
            return Ok(());
        }
        let mut rig = Rig::default();
        let mut parts = Vec::new();
        if kind == 1 {
            let (r, meshes) = model::decode(data, a)?;
            rig = r;
            for ((node, alpha), m) in meshes {
                parts.push(Part::upload(g, m, node, alpha, None)?);
            }
        } else if kind == 5 {
            if !data.len().is_multiple_of(192) {
                return Err("path size".into());
            }
            let indices = (0..data.len() as u32 / 192)
                .flat_map(|i| {
                    let a = i * 4;
                    [a, a + 1, a + 2, a, a + 2, a + 3]
                })
                .collect();
            parts.push(Part::upload(
                g,
                Mesh {
                    indices,
                    ..Mesh::default()
                },
                None,
                true,
                Some(data),
            )?);
        } else if (2..=4).contains(&kind) {
            parts.push(Part::upload(
                g,
                Mesh::primitive(kind, a.clamp(3, 128) as usize, b.clamp(2, 128) as usize),
                None,
                false,
                None,
            )?);
        } else {
            if !data.len().is_multiple_of(32) {
                return Err("vertex size".into());
            }
            if data.is_empty() || indices.iter().any(|&i| i as usize >= data.len() / 32) {
                return Err("terrain index out of bounds".into());
            }
            parts.push(Part::upload(
                g,
                Mesh {
                    indices,
                    ..Mesh::default()
                },
                None,
                false,
                Some(data),
            )?);
        }
        self.assets.insert(
            id,
            Asset {
                sampled: None,
                rig,
                parts,
            },
        );
        Ok(())
    }
    // Both rejected and drawn parts matter. A camera move only needs a new
    // stream if a part enters or leaves the frustum. Lights and animated
    // instances have no static_vp and always rebuild.
    fn reuse_instances(&mut self, vp: &[f32]) -> bool {
        let Some(previous) = &mut self.static_vp else {
            return false;
        };
        if previous != vp {
            let frustum = Frustum::new(Mat4::from_cols_slice(vp));
            if self
                .visibility
                .iter()
                .any(|&(center, radius, visible)| frustum.visible(center, radius) != visible)
            {
                return false;
            }
            previous.copy_from_slice(vp);
        }
        true
    }

    fn build(&mut self, f: &mut Frame) {
        self.visibility.clear();
        let mut reusable = true;
        let frustum = Frustum::new(Mat4::from_cols_slice(&f.args));
        for batch in self.batches.values_mut() {
            batch.data.clear();
        }
        for n in self.scene.nodes.values().filter(|n| n.visible) {
            let u = n.state;
            if u.time < 0. || matches!(u.shader, 11 | particles::FIRE | particles::SIEGE) {
                reusable = false;
            }
            if u.shader == particles::FIRE || u.shader == particles::SIEGE {
                if !frustum.visible(n.world.w_axis.truncate(), 3. + u.options[1]) {
                    continue;
                }
                let emit = |p: particles::Particle| {
                    let transparent = p.color[3] < 1.;
                    let key = Key {
                        pass: u8::from(transparent),
                        shader: i32::from(!transparent),
                        asset: u.asset,
                        part: 0,
                        cast: false,
                    };
                    self.batches.entry(key).or_default().data.push(Instance {
                        matrix: (n.world * p.transform).to_cols_array(),
                        tint: p.color,
                        options: [0., 0.9, 0., 0.],
                        weights: [0.; 4],
                    });
                };
                if u.shader == particles::FIRE {
                    particles::fire(f.args[19], u.options[0], emit);
                } else {
                    particles::siege(f.args[19], u.options[0], u.options[1], emit);
                }
                continue;
            }
            if u.shader == 11 {
                if frustum.visible(n.world.w_axis.truncate(), u.options[0]) {
                    f.spot(n.world, u.options);
                }
                continue;
            }
            let Some(asset) = self.assets.get_mut(&u.asset) else {
                continue;
            };
            let t = if u.time < 0. && asset.rig.duration > 0. {
                f.args[19] % asset.rig.duration
            } else {
                u.time.max(0.)
            };
            if asset.sampled != Some((t, u.turret)) && asset.parts.iter().any(|p| p.node.is_some())
            {
                asset.sampled = Some((t, u.turret));
                asset.rig.sample(t, u.turret);
            }
            for (i, p) in asset.parts.iter().enumerate() {
                let (local, weights) = asset.rig.part(p.node);
                let world = n.world * local;
                let scale = world
                    .x_axis
                    .length()
                    .max(world.y_axis.length())
                    .max(world.z_axis.length());
                if scale <= 1e-7 {
                    continue;
                }
                let center = world.transform_point3(p.center);
                let radius = p.radius * scale;
                if !matches!(u.shader, 7..=9) {
                    let visible = frustum.visible(center, radius);
                    if reusable {
                        self.visibility.push((center, radius, visible));
                    }
                    if !visible {
                        continue;
                    }
                }
                let pass = match u.shader {
                    PATH => {
                        if u.options[1] == 6. {
                            3
                        } else {
                            4
                        }
                    }
                    9 => 2,
                    6 => 1,
                    _ if p.blend || u.tint[3] < 0.999 => 1,
                    _ => 0,
                };
                let key = Key {
                    pass,
                    shader: u.shader,
                    asset: u.asset,
                    part: i,
                    cast: pass == 0 && u.options[3] > 0. && matches!(u.shader, 0 | 2),
                };
                self.batches.entry(key).or_default().data.push(Instance {
                    matrix: world.to_cols_array(),
                    tint: u.tint,
                    options: u.options,
                    weights: weights.to_array(),
                });
            }
        }
        self.static_vp = reusable.then(|| f.args[..16].try_into().unwrap());
        self.instances.clear();
        for b in self.batches.values_mut() {
            b.offset = (self.instances.len() * std::mem::size_of::<Instance>()) as i32;
            self.instances.extend_from_slice(&b.data);
        }
    }
    pub unsafe fn render(&mut self, args: [f32; 48], updates: &[Update]) -> Result<usize> {
        self.scene.apply(updates);
        let mut f = Frame::new(args);
        let rebuild = !updates.is_empty() || !self.reuse_instances(&args[..16]);
        if rebuild {
            self.build(&mut f);
        }
        let g = &self.gl;
        g.bind_buffer(gl::ARRAY_BUFFER, Some(self.stream));
        if rebuild && !self.instances.is_empty() {
            g.buffer_data_u8_slice(
                gl::ARRAY_BUFFER,
                bytemuck::cast_slice(&self.instances),
                gl::STREAM_DRAW,
            );
        }
        let mut draws = 0;
        if rebuild {
            self.cached_sun = None;
        }
        // Powered mode uses a 1024² sun map. Mobile mode allocates only
        // 128² tiles for local lights, and only while a lamp is visible.
        let sun = args[39] > 0.;
        let needs_atlas = sun || (args[39] < 0. && f.spots > 0);
        if self
            .shadow
            .as_ref()
            .is_some_and(|s| !needs_atlas || s.sun != sun)
        {
            let atlas = self.shadow.take().unwrap();
            self.cached_sun = None;
            g.delete_framebuffer(atlas.target);
            g.delete_texture(atlas.texture);
        }
        if needs_atlas && self.shadow.is_none() {
            self.shadow = Some(Shadow::new(g, sun)?);
        }
        let shadows = needs_atlas && (!sun || self.cached_sun != Some(f.shadow));
        let sun_passes = usize::from(sun);
        let passes = if shadows { sun_passes + f.spots } else { 0 };
        for pass_index in 0..=passes {
            let depth = pass_index < passes;
            let matrix = if !depth {
                None
            } else if pass_index < sun_passes {
                Some(&f.shadow)
            } else {
                Some(&f.spot_vp[pass_index - sun_passes])
            };
            let lamp_frustum = matrix
                .filter(|_| pass_index >= sun_passes)
                .map(|vp| Frustum::new(Mat4::from_cols_array(vp)));
            g.depth_mask(true);
            g.disable(gl::BLEND);
            if depth {
                if pass_index == 0 {
                    self.cached_sun = sun.then_some(f.shadow);
                    g.bind_texture(gl::TEXTURE_2D, None);
                    g.bind_framebuffer(gl::FRAMEBUFFER, Some(self.shadow.as_ref().unwrap().target));
                    g.clear(gl::DEPTH_BUFFER_BIT);
                }
                if pass_index < sun_passes {
                    g.viewport(0, 0, SIZE, SIZE);
                } else {
                    let i = (pass_index - sun_passes) as i32;
                    let (tile, base) = if sun { (TILE, SIZE) } else { (MOBILE_TILE, 0) };
                    g.viewport((i % 4) * tile, base + (i / 4) * tile, tile, tile);
                }
            } else {
                g.bind_framebuffer(gl::FRAMEBUFFER, None);
                if let Some(s) = &self.shadow {
                    g.bind_texture(gl::TEXTURE_2D, Some(s.texture));
                }
                g.viewport(0, 0, args[20] as i32, args[21] as i32);
                g.clear_color(args[24], args[25], args[26], args[27]);
                g.clear(gl::DEPTH_BUFFER_BIT | gl::COLOR_BUFFER_BIT);
            }
            let mut cull = false;
            let mut shader = -1;
            let mut pass = 0;
            for (key, b) in &self.batches {
                if b.data.is_empty() || (depth && !key.cast) {
                    continue;
                }
                let part = &mut self.assets.get_mut(&key.asset).unwrap().parts[key.part];
                if let Some(frustum) = &lamp_frustum {
                    if !b.data.iter().any(|instance| {
                        let m = Mat4::from_cols_array(&instance.matrix);
                        let r = part.radius
                            * m.x_axis
                                .length()
                                .max(m.y_axis.length())
                                .max(m.z_axis.length());
                        frustum.visible(m.transform_point3(part.center), r)
                    }) {
                        continue;
                    }
                }
                if pass != key.pass {
                    pass = key.pass;
                    g.enable(gl::BLEND);
                    g.blend_func(
                        gl::ONE,
                        if pass == 2 {
                            gl::ONE
                        } else {
                            gl::ONE_MINUS_SRC_ALPHA
                        },
                    );
                    g.depth_mask(pass >= 3);
                }
                let kind = match key.shader {
                    _ if depth => SHADOW,
                    3 | 5 if args[22] > 0. => 4,
                    shader => shader,
                };
                if shader != kind {
                    shader = kind;
                    if let std::collections::hash_map::Entry::Vacant(e) = self.programs.entry(kind)
                    {
                        e.insert(Program::compile(g, kind)?);
                    }
                    self.programs[&kind].bind(g, &f, matrix);
                }
                // Only the globe ocean has guaranteed outward winding and
                // an exterior camera. Skip the far hemisphere before shading.
                let ocean = key.shader == 5;
                if cull != ocean {
                    cull = ocean;
                    if cull {
                        g.enable(gl::CULL_FACE);
                    } else {
                        g.disable(gl::CULL_FACE);
                    }
                }
                g.bind_vertex_array(Some(part.vao));
                // The same stream buffer survives orphaning. The VAO keeps its
                // attribute offsets across frames, shadow passes and uploads.
                if part.stream_offset != Some(b.offset) {
                    for j in 0..7 {
                        g.vertex_attrib_pointer_f32(
                            5 + j,
                            4,
                            gl::FLOAT,
                            false,
                            std::mem::size_of::<Instance>() as i32,
                            b.offset + 16 * j as i32,
                        );
                    }
                    part.stream_offset = Some(b.offset);
                }
                g.draw_elements_instanced(
                    gl::TRIANGLES,
                    part.count,
                    part.index_type,
                    0,
                    b.data.len() as i32,
                );
                draws += 1;
            }
            if cull {
                g.disable(gl::CULL_FACE);
            }
        }
        g.bind_vertex_array(None);
        g.invalidate_framebuffer(gl::FRAMEBUFFER, &[gl::DEPTH]);
        Ok(draws)
    }
}
impl Drop for Renderer {
    fn drop(&mut self) {
        unsafe {
            let g = &self.gl;
            for a in self.assets.drain().map(|(_, a)| a) {
                for part in a.parts {
                    part.destroy(g);
                }
            }
            for p in self.programs.values() {
                g.delete_program(p.handle);
            }
            g.delete_buffer(self.stream);
            if let Some(s) = &self.shadow {
                g.delete_framebuffer(s.target);
                g.delete_texture(s.texture);
            }
        }
    }
}

#[cfg(all(test, target_os = "linux"))]
#[path = "headless.rs"]
mod headless;
