//! All GL names are local to the current EGL context and its render thread.
use crate::{
    model::{self, Mesh, Rig, Vertex},
    scene::{Frustum, Scene, Update},
};
use glam::{Mat4, Vec3};
use glow::{self as gl, HasContext};
use std::collections::{BTreeMap, HashMap};
type Result<T> = std::result::Result<T, String>;
const SHADOW: i32 = 10;
const PATH: i32 = 8;
const SIZE: i32 = 1024;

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
            "spots",
            "lamp",
            "beam",
        ]
        .into_iter()
        .filter_map(|s| g.get_uniform_location(handle, s).map(|p| (s, p)))
        .collect();
        Ok(Self { handle, locations })
    }
    unsafe fn bind(&self, g: &gl::Context, f: &Frame, depth: bool) {
        g.use_program(Some(self.handle));
        let u = |s| self.locations.get(s);
        g.uniform_matrix_4_f32_slice(
            u("vp"),
            false,
            if depth { &f.shadow } else { &f.args[..16] },
        );
        if depth {
            return;
        }
        g.uniform_matrix_4_f32_slice(u("shadowVP"), false, &f.shadow);
        g.uniform_3_f32_slice(u("eye"), &f.args[16..19]);
        g.uniform_2_f32(u("resolution"), f.args[20], f.args[21]);
        for (name, start) in [("sun", 28), ("fill", 32), ("daylight", 36), ("clock", 40)] {
            g.uniform_4_f32_slice(u(name), &f.args[start..start + 4]);
        }
        g.uniform_1_i32(u("spots"), f.spots as i32);
        if f.spots > 0 {
            g.uniform_4_f32_slice(u("lamp"), &f.lamps[..f.spots * 4]);
            g.uniform_4_f32_slice(u("beam"), &f.beams[..f.spots * 4]);
        }
    }
}

struct Frame {
    args: [f32; 48],
    shadow: [f32; 16],
    spots: usize,
    lamps: [f32; 32],
    beams: [f32; 32],
}
impl Frame {
    fn new(args: [f32; 48]) -> Self {
        let dir = Vec3::from_slice(&args[28..]).normalize_or(Vec3::Y);
        let target = Vec3::from_slice(&args[44..]);
        let radius = args[47].clamp(2., 2000.);
        let view = Mat4::look_at_rh(
            target + dir * radius * 2.,
            target,
            if dir.y.abs() > 0.97 { Vec3::Z } else { Vec3::Y },
        );
        let shadow =
            Mat4::orthographic_rh_gl(-radius, radius, -radius, radius, 0.01, radius * 4.) * view;
        Self {
            args,
            shadow: shadow.to_cols_array(),
            spots: 0,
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
    }
}

struct Shadow {
    target: gl::Framebuffer,
    texture: gl::Texture,
}
impl Shadow {
    unsafe fn new(g: &gl::Context) -> Result<Self> {
        let target = g.create_framebuffer()?;
        let texture = g.create_texture()?;
        let t = gl::TEXTURE_2D;
        g.bind_texture(t, Some(texture));
        g.tex_storage_2d(t, 1, gl::DEPTH_COMPONENT24, SIZE, SIZE);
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
        Ok(Self { target, texture })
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
        paths: Option<&[u8]>,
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
        let (center, radius) = if let Some(paths) = paths {
            buffer(gl::ARRAY_BUFFER, paths)?;
            attr(g, 0, 3, 48, 0);
            attr(g, 1, 4, 48, 12);
            attr(g, 2, 4, 48, 28);
            g.enable_vertex_attrib_array(3);
            g.vertex_attrib_pointer_f32(3, 4, gl::UNSIGNED_BYTE, true, 48, 44);
            (Vec3::ZERO, f32::INFINITY)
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
        g.bind_vertex_array(None);
        Ok(Self {
            node,
            blend,
            center,
            radius,
            vao,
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
            let vertices = data
                .chunks_exact(32)
                .map(|bytes| {
                    let p: [f32; 8] = bytemuck::pod_read_unaligned(bytes);
                    Vertex {
                        p: [p[0], p[1], p[2]],
                        n: [p[3], p[4], p[5]],
                        uv: [p[6], p[7]],
                        color: [1.; 4],
                        surface: [0.; 4],
                    }
                })
                .collect();
            parts.push(Part::upload(
                g,
                Mesh {
                    vertices,
                    indices,
                    shapes: vec![],
                },
                None,
                false,
                None,
            )?);
        }
        self.assets.insert(id, Asset { rig, parts });
        Ok(())
    }
    fn build(&mut self, f: &mut Frame) {
        let frustum = Frustum::new(Mat4::from_cols_slice(&f.args));
        for batch in self.batches.values_mut() {
            batch.data.clear();
        }
        for n in self.scene.nodes.values().filter(|n| n.visible) {
            let u = n.state;
            if u.shader == 11 {
                f.spot(n.world, u.options);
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
            if asset.parts.iter().any(|p| p.node.is_some()) {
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
                if !matches!(u.shader, 7..=9) && !frustum.visible(center, radius) {
                    continue;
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
        self.instances.clear();
        for b in self.batches.values_mut() {
            b.offset = (self.instances.len() * std::mem::size_of::<Instance>()) as i32;
            self.instances.extend_from_slice(&b.data);
        }
    }
    pub unsafe fn render(&mut self, args: [f32; 48], updates: &[Update]) -> Result<usize> {
        self.scene.apply(updates);
        let mut f = Frame::new(args);
        self.build(&mut f);
        let g = &self.gl;
        g.bind_buffer(gl::ARRAY_BUFFER, Some(self.stream));
        if !self.instances.is_empty() {
            g.buffer_data_u8_slice(
                gl::ARRAY_BUFFER,
                bytemuck::cast_slice(&self.instances),
                gl::STREAM_DRAW,
            );
        }
        let mut draws = 0;
        for depth in [true, false] {
            if depth {
                if f.args[39] <= 0. {
                    continue;
                }
                if self.shadow.is_none() {
                    self.shadow = Some(Shadow::new(g)?);
                }
                let s = self.shadow.as_ref().unwrap();
                g.bind_texture(gl::TEXTURE_2D, None);
                g.bind_framebuffer(gl::FRAMEBUFFER, Some(s.target));
                g.viewport(0, 0, SIZE, SIZE);
            } else {
                g.bind_framebuffer(gl::FRAMEBUFFER, None);
                if let Some(s) = &self.shadow {
                    g.bind_texture(gl::TEXTURE_2D, Some(s.texture));
                }
                g.viewport(0, 0, args[20] as i32, args[21] as i32);
                g.clear_color(args[24], args[25], args[26], args[27]);
            }
            g.depth_mask(true);
            g.disable(gl::BLEND);
            g.clear(gl::DEPTH_BUFFER_BIT | gl::COLOR_BUFFER_BIT);
            let mut shader = -1;
            let mut pass = 0;
            for (key, b) in &self.batches {
                if b.data.is_empty() || (depth && !key.cast) {
                    continue;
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
                let kind = if depth { SHADOW } else { key.shader };
                if shader != kind {
                    shader = kind;
                    if let std::collections::hash_map::Entry::Vacant(e) = self.programs.entry(kind)
                    {
                        e.insert(Program::compile(g, kind)?);
                    }
                    self.programs[&kind].bind(g, &f, depth);
                }
                let part = &self.assets[&key.asset].parts[key.part];
                g.bind_vertex_array(Some(part.vao));
                for j in 0..7 {
                    attr(g, 5 + j, 4, 112, b.offset + 16 * j as i32);
                    g.vertex_attrib_divisor(5 + j, 1);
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
