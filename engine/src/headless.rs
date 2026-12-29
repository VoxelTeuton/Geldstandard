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
        for kind in [0, 1, 2, 3, 5, 6, 7, 8, 9, 10] {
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
        f[39] = 0.;
        assert!(r.render(f, &[]).unwrap() < single);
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
        drop(r);
        eglMakeCurrent(d, null_mut(), null_mut(), null_mut());
        eglDestroyContext(d, context);
        eglDestroySurface(d, surface);
        eglTerminate(d);
    }
}
