use super::*;
use std::ffi::c_void;
type Handle = *mut c_void;
#[link(name = "EGL")]
extern "C" {
    fn eglGetDisplay(d: Handle) -> Handle;
    fn eglInitialize(d: Handle, maj: *mut i32, min: *mut i32) -> u32;
    fn eglChooseConfig(
        d: Handle,
        attr: *const i32,
        c: *mut Handle,
        size: i32,
        count: *mut i32,
    ) -> u32;
    fn eglCreatePbufferSurface(d: Handle, c: Handle, attr: *const i32) -> Handle;
    fn eglCreateContext(d: Handle, c: Handle, s: Handle, attr: *const i32) -> Handle;
    fn eglMakeCurrent(d: Handle, a: Handle, b: Handle, c: Handle) -> u32;
    fn eglDestroySurface(d: Handle, s: Handle) -> u32;
    fn eglDestroyContext(d: Handle, c: Handle) -> u32;
    fn eglTerminate(d: Handle) -> u32;
}
#[test]
#[ignore = "needs EGL_PLATFORM=surfaceless and Mesa GLES"]
fn headless() {
    use std::ptr::null_mut;
    unsafe {
        let d = eglGetDisplay(null_mut());
        assert_ne!(eglInitialize(d, null_mut(), null_mut()), 0);
        let mut c = null_mut();
        let mut count = 0;
        let config = [0x3033, 1, 0x3040, 64, 0x3025, 24, 0x3024, 8, 0x3038];
        assert_ne!(
            eglChooseConfig(d, config.as_ptr(), &mut c, 1, &mut count),
            0
        );
        assert_eq!(count, 1);
        let surface = eglCreatePbufferSurface(d, c, [0x3057, 256, 0x3056, 256, 0x3038].as_ptr());
        let context = eglCreateContext(d, c, null_mut(), [0x3098, 3, 0x3038].as_ptr());
        assert_ne!(eglMakeCurrent(d, surface, surface, context), 0);
        let mut r = Renderer::new().unwrap();
        for kind in [0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10] {
            let p = Program::compile(&r.gl, kind).unwrap();
            r.gl.delete_program(p.handle);
        }
        let mut f = [0.; 48];
        let vp = crate::scene::camera(&[
            0., 1.5, 4., 0., 0.4, 0., 0., 1., 0., 28., 1., 0., 0., 0.1, 100., 0.,
        ]);
        f[..16].copy_from_slice(&vp[..16]);
        f[16..22].copy_from_slice(&[0., 1.5, 4., 0., 256., 256.]);
        f[28..32].copy_from_slice(&[0., 1., 0., 0.7]);
        f[36..40].fill(1.);
        f[43] = 0.5;
        let glb = std::fs::read("../assets/3d/spielbrett/glb/hauptbahnhof.glb").unwrap();
        r.upload(1, 1, 0, 0, &glb, vec![]).unwrap();
        let a = Update {
            id: 1,
            asset: 1,
            shader: 2,
            scale: [1.; 3],
            rotation: [0., 0., 0., 2.],
            tint: [1., 0., 0., 1.],
            options: [0., 0., 1., 1.],
            ..bytemuck::Zeroable::zeroed()
        };
        let single = r.render(f, &[a]).unwrap();
        assert!(single >= 2);
        let mut pixels = vec![0; 256 * 256 * 4];
        r.gl.read_pixels(
            0,
            0,
            256,
            256,
            gl::RGBA,
            gl::UNSIGNED_BYTE,
            gl::PixelPackData::Slice(Some(&mut pixels)),
        );
        assert_eq!(r.gl.get_error(), gl::NO_ERROR);
        let coverage = pixels.chunks_exact(4).filter(|p| p[0] > 10).count();
        eprintln!("station pixels {coverage}, draws {single}");
        assert!((2000..50000).contains(&coverage));
        assert_eq!(
            r.render(
                f,
                &[Update {
                    id: 2,
                    position: [0.5, 0., 0.],
                    ..a
                }]
            )
            .unwrap(),
            single
        );
        // The reused draw list and depth atlas must survive a water-only frame.
        let ptr = r.instances.as_ptr();
        f[40] += 0.1;
        assert!(r.render(f, &[]).unwrap() < single);
        assert_eq!(r.instances.as_ptr(), ptr);
        assert!(r.static_vp.is_some() && r.cached_sun.is_some());
        // A small pan must keep the existing batches and sun map. Move
        // completely off screen and back to verify both visibility changes.
        let mut pan = f;
        pan[12] += 0.01;
        assert!(r.render(pan, &[]).unwrap() < single);
        assert_eq!(r.static_vp.unwrap(), pan[..16]);
        assert!(!r.instances.is_empty());
        pan[12] += 1000.;
        assert_eq!(r.render(pan, &[]).unwrap(), 0);
        assert!(r.instances.is_empty());
        assert_eq!(r.render(f, &[]).unwrap(), single);
        // A lamp uses a second tile of the depth atlas, without rebinding
        // per-instance colors or shadowing the light source itself.
        let lamp = Update {
            id: 3,
            asset: 0,
            shader: 11,
            position: [-2., 1., 0.],
            options: [4.8, 1., 0., 0.],
            ..a
        };
        assert!(r.render(f, &[lamp]).unwrap() > single);
        assert_eq!(r.gl.get_error(), gl::NO_ERROR);
        f[39] = 0.;
        assert!(r.render(f, &[]).unwrap() < single);
        assert!(r.shadow.is_none() && r.cached_sun.is_none());
        assert_eq!(
            r.render(
                f,
                &[
                    Update { shader: -1, ..a },
                    Update {
                        id: 2,
                        shader: -1,
                        ..a
                    }
                ]
            )
            .unwrap(),
            0
        );
        let red = Update {
            position: [-0.8, 0., 0.],
            ..a
        };
        let blue = Update {
            id: 2,
            position: [0.8, 0., 0.],
            tint: [0., 0., 1., 1.],
            ..a
        };
        assert_eq!(
            r.render(f, &[red, blue, Update { shader: -1, ..lamp }])
                .unwrap(),
            1
        );
        r.gl.read_pixels(
            0,
            0,
            256,
            256,
            gl::RGBA,
            gl::UNSIGNED_BYTE,
            gl::PixelPackData::Slice(Some(&mut pixels)),
        );
        let mut left = 0;
        let mut right = 0;
        for (i, p) in pixels.chunks_exact(4).enumerate() {
            if i % 256 < 128 && p[0] > 100 && p[1] < 5 && p[2] < 5 {
                left += 1;
            }
            if i % 256 >= 128 && p[2] > 100 && p[1] < 5 && p[0] < 5 {
                right += 1;
            }
        }
        assert!(
            left > 100 && right > 100,
            "red pixels {left}, blue pixels {right}"
        );
        // Changing the power profile must select the cheaper water shader
        // without uploading nodes or invalidating the existing vertex array.
        let water = Update { shader: 5, ..red };
        let draws = r.render(f, &[water]).unwrap();
        assert!(r.programs.contains_key(&5));
        assert!(!r.gl.is_enabled(gl::CULL_FACE));
        f[22] = 1.;
        assert_eq!(r.render(f, &[]).unwrap(), draws);
        assert!(r.programs.contains_key(&4));
        assert_eq!(r.gl.get_error(), gl::NO_ERROR);
        r.upload(1, -1, 0, 0, &[], vec![]).unwrap();
        assert_eq!(r.render(f, &[]).unwrap(), 0);
        assert!(r.batches.is_empty());
        check_lamp_shadow(&mut r);
        drop(r);
        eglMakeCurrent(d, null_mut(), null_mut(), null_mut());
        eglDestroyContext(d, context);
        eglDestroySurface(d, surface);
        eglTerminate(d);
    }
}

// An overhead camera sees a white receiver. The red channel at x = 0.9
// must go dark behind a wall that only intersects the lamp's view.
unsafe fn check_lamp_shadow(r: &mut Renderer) {
    let mut f = [0.; 48];
    let vp = crate::scene::camera(&[
        0., 4., 0., 0., 0., 0., 0., 0., -1., -2., 2., -2., 2., 0.1, 10., 1.,
    ]);
    f[..16].copy_from_slice(&vp[..16]);
    f[16..22].copy_from_slice(&[0., 4., 0., 0., 256., 256.]);
    f[29] = 1.;
    f[47] = 3.;
    r.upload(5, 2, 0, 0, &[], vec![]).unwrap();
    let floor = Update {
        id: 5,
        asset: 5,
        position: [0., -0.02, 0.],
        scale: [4., 0.04, 4.],
        rotation: [0., 0., 0., 2.],
        tint: [1.; 4],
        options: [0., 0., 0., 1.],
        ..bytemuck::Zeroable::zeroed()
    };
    let wall = Update {
        id: 6,
        position: [-0.3, 0.4, 0.],
        scale: [0.2, 0.8, 1.],
        ..floor
    };
    let lamp = Update {
        id: 7,
        asset: 0,
        shader: 11,
        position: [-1.5, 0.6, 0.],
        scale: [1.; 3],
        options: [4.8, 2., 0., 0.],
        ..floor
    };
    let red = |g: &gl::Context| {
        let mut pixel = [0; 4];
        g.read_pixels(
            185,
            128,
            1,
            1,
            gl::RGBA,
            gl::UNSIGNED_BYTE,
            gl::PixelPackData::Slice(Some(&mut pixel)),
        );
        assert_eq!(g.get_error(), gl::NO_ERROR);
        pixel[0]
    };
    for sun in [1., -1.] {
        f[39] = sun;
        r.render(f, &[floor, lamp, Update { shader: -1, ..wall }])
            .unwrap();
        assert!(red(&r.gl) > 140);
        r.render(f, &[wall]).unwrap();
        assert!(red(&r.gl) < 20);
    }
    r.render(f, &[Update { shader: -1, ..lamp }]).unwrap();
    assert!(r.shadow.is_none());
}
