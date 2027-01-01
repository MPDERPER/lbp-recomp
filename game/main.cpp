/*
 * ps3recomp game project -- entry point template.
 *
 * This is the runner. It boots a lifted title through the toolkit's PPU
 * scaffold: allocate the flat guest VM, load the PPU ELF named on the command
 * line, register the lifted function table and the HLE NID handlers, start a
 * frame clock, and dispatch the entry OPD.
 *
 * The scaffold does the work; nothing below reimplements it. ppu_load_elf,
 * ppu_recomp_register, ppu_hle_init, ppu_sysprx_register, ppu_fs_register,
 * lv2_init_syscalls and ppu_run all come from the toolkit, compiled into this
 * project from PS3RECOMP_DIR (see CMakeLists.txt). What is left here is the
 * part a port owns: which backend to present through, how the frame clock is
 * paced, and whatever diagnostics the title turns out to need.
 *
 * runtime/ppu/tests/boot_main.cpp in the toolkit is the same boot in its
 * fully-instrumented form -- crash filter, hang watchdog, guest-PC sampling
 * profiler. Read it when a boot goes wrong; copy from it what the title
 * needs. It is deliberately not what a fresh project starts with.
 *
 * The one part that IS duplicated from it is the frame clock below, because a
 * port is expected to change its pacing and a shared one would be the wrong
 * shape for that. It was copied faithfully, comments and all. If a pacing bug
 * is fixed in one of the two, look at the other.
 *
 * This builds on Windows, macOS and Linux. CI builds and runs it against the
 * boot smoke title on the last two, and compile-checks it against clang-cl on
 * the first (tools/check_ppu_scaffold.py).
 */

/* The lifter's generated header, which declares ppu_context and the function
 * table. It comes first: everything below is written against that struct. */
#include "ppu_recomp.h"

/* The Win32 names -- Sleep, GetTickCount64, CreateThread, InterlockedIncrement,
 * VirtualAlloc, the scalar typedefs -- from one place. On Windows this is a
 * passthrough to <windows.h>; off Windows the toolkit's shim supplies the same
 * names over pthreads and mmap, so the call sites below are written once. */
#include "win32_compat.h"
#include "ps3emu/thread_name.h"

#include "port_extension.h"   /* optional build extensions (PORT_EXTENSIONS) */

#include <atomic>
#include <limits.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#ifdef __ANDROID__
#include <dirent.h>
#include <dlfcn.h>
#include <time.h>
#include <vector>
#endif

#ifndef _WIN32
#include "guest_arena.h"   /* the 4 GB aligned guest arena, see alloc_guest_vm */
#endif

#if defined(__APPLE__)
#include <CoreFoundation/CoreFoundation.h>   /* the main thread's run loop, see run_guest */
#include <pthread.h>
#endif

#ifdef _WIN32
/* timeBeginPeriod: <windows.h> arrives with WIN32_LEAN_AND_MEAN set, which
 * excludes the multimedia timer API, so it is asked for by name -- and after
 * windows.h, since timeapi.h uses UINT. No shim exists off Windows because
 * there is nothing to shim: the 15.6 ms default timer granularity this works
 * around is a Windows problem. */
#include <timeapi.h>
#endif

/* ---------------------------------------------------------------------------
 * What the scaffold gives this file
 * -----------------------------------------------------------------------*/
extern "C" {
uint32_t ppu_load_elf(const char* path);      /* ELF -> guest RAM, returns entry OPD */
void     ppu_recomp_register(void);           /* generated: lifted table -> address map */
void     ppu_hle_init(void);                  /* firmware import NID -> HLE handler */
void     ppu_sysprx_register(void);           /* boot-critical CRT (sys_initialize_tls, ...) */
void     ppu_fs_register(void);               /* cellFs over the real game directory */
void     lv2_init_syscalls(void);             /* the lv2 syscall table */
int      ppu_run(uint32_t entry_opd, uint32_t stack_top);

/* This project's own: load whatever real system PRX modules the title needs
 * into guest RAM and register their exports. stubs.cpp has the empty version
 * a game with no lifted PRX wants. */
void     ps3_load_prx_modules(void);

extern const char* ppu_vfs_root;              /* host dir the PS3 mount points map into */
extern "C" void cellGame_init_from_paramsfo(const char* path);
void     ps3_host_quit(const char* why);      /* cellSysutil.c: REQUEST_EXITGAME, then exit 0 */

/* sys_ppu_thread.c: the main thread's stack, as sys_ppu_thread_get_stack_information
 * reports it. Left at 0 it names VM_STACK_BASE, the first created thread's stack. */
extern uint32_t g_ppu_main_stack_addr;
extern uint32_t g_ppu_main_stack_size;

/* The status the guest handed to sys_process_exit. A title that exits that way
 * never returns through ppu_run, so this is only read on the path where the
 * entry function unwound instead. */
extern int     g_sys_process_exit_called;
extern int32_t g_sys_process_exit_code;

/* Host-provided symbols the runtime and the HLE libraries link against. */
uint8_t* vm_base = nullptr;
extern uint32_t ppu_vm_size;                  /* ppu_loader.cpp: the OOB guard */

/* Guest-callback dispatch. g_ps3_guest_caller is the hook the HLE runtime
 * calls back into recompiled code through -- cellSysutil events and the GCM
 * vblank/flip handlers. ppu_guest_call does the OPD -> dispatch. */
typedef void (*ps3_guest_caller_fn)(uint32_t, uint64_t, uint64_t, uint64_t, uint64_t,
                                    uint64_t, uint64_t, uint64_t, uint64_t);
extern ps3_guest_caller_fn g_ps3_guest_caller;
uint64_t ppu_guest_call(uint32_t, uint64_t, uint64_t, uint64_t, uint64_t,
                        uint64_t, uint64_t, uint64_t, uint64_t);

/* The GCM half of the frame clock. */
void     cellGcmTickVBlank(void);
void     cellGcmTickFlip(void);
int      cellGcm_take_flip_pending(void);
void     cellGcm_rsx_process_fifo(void);      /* drain get -> put */
void     cellGcm_fifo_kick_wait(unsigned ms); /* idle wait, woken by a kick */
unsigned cellGcm_flip_request_count(void);
}

/* ---------------------------------------------------------------------------
 * RSX present backend
 * -----------------------------------------------------------------------*/
/* D3D12 on Windows, Metal on Apple, and the null backend's headless software
 * path anywhere else -- the same selection runtime/host/host_posix.c and the
 * toolkit's boot harness make. All three expose the same three entry points,
 * so the frame clock below is backend-agnostic. */
#if defined(_WIN32) && !defined(PS3RECOMP_RSX_VULKAN)  /* LBP: Vulkan on Windows too, as on Android */
extern "C" int  rsx_d3d12_backend_init(uint32_t w, uint32_t h, const char* title);
extern "C" void rsx_d3d12_backend_present(void);
extern "C" int  rsx_d3d12_backend_pump_messages(void);
#  define rsx_backend_init    rsx_d3d12_backend_init
#  define rsx_backend_present rsx_d3d12_backend_present
#  define rsx_backend_pump    rsx_d3d12_backend_pump_messages
#  define RSX_BACKEND_NAME    "D3D12"
#elif defined(__APPLE__)
extern "C" int  rsx_metal_backend_init(uint32_t w, uint32_t h, const char* title);
extern "C" void rsx_metal_backend_present(void);
extern "C" int  rsx_metal_backend_pump_messages(void);
#  define rsx_backend_init    rsx_metal_backend_init
#  define rsx_backend_present rsx_metal_backend_present
#  define rsx_backend_pump    rsx_metal_backend_pump_messages
#  define RSX_BACKEND_NAME    "Metal"
#elif defined(PS3RECOMP_RSX_VULKAN)
extern "C" int  rsx_vulkan_backend_init(uint32_t w, uint32_t h, const char* title);
extern "C" void rsx_vulkan_backend_present(void);
extern "C" int  rsx_vulkan_backend_pump_messages(void);
#  define rsx_backend_init    rsx_vulkan_backend_init
#  define rsx_backend_present rsx_vulkan_backend_present
#  define rsx_backend_pump    rsx_vulkan_backend_pump_messages
#  define RSX_BACKEND_NAME    "Vulkan"
#else
extern "C" int  rsx_null_backend_init(uint32_t w, uint32_t h, const char* title);
extern "C" void rsx_null_backend_present(void);
extern "C" int  rsx_null_backend_pump_messages(void);
#  define rsx_backend_init    rsx_null_backend_init
#  define rsx_backend_present rsx_null_backend_present
#  define rsx_backend_pump    rsx_null_backend_pump_messages
#  define RSX_BACKEND_NAME    "null (headless software)"
#endif

/* ---------------------------------------------------------------------------
 * Configuration
 * -----------------------------------------------------------------------*/
/* The flat VM must span every region the PS3 memory map uses, not just the
 * game image: sys_ppu_thread_create puts thread stacks at 0xD0000000, so a
 * smaller arena makes every spawned thread's stack access out of bounds. */
#define VM_SIZE       0x100010000ull   /* the full 32-bit guest space + a 64K guard */
#define STACK_TOP     0x0FF00000u      /* main-thread stack, below the 0x10000000 segment */
#define STACK_SIZE    0x00100000u      /* what the main thread is told it has */
#define WINDOW_WIDTH  1280
#define WINDOW_HEIGHT 720

/* ---------------------------------------------------------------------------
 * Frame clock
 * -----------------------------------------------------------------------*/
/* On real hardware the RSX raises a vblank interrupt about 60 times a second
 * and that is what drives the game's frame loop. With no RSX it is synthesized
 * here: a host thread calls cellGcmTickVBlank/TickFlip, which invoke the
 * handlers the guest registered, and drains the GCM FIFO. Without this the
 * title initialises, registers its handlers and then waits forever.
 *
 * The ticks are driven off real elapsed time rather than off how long present()
 * took. A hidden or occluded window makes present block hard, and pacing the
 * ticks behind it paces the whole game behind it. */
static volatile LONG g_frames_presented = 0;

/* Frames handed to the backend at a guest FLIP boundary -- one per frame the
 * guest actually finished. The presents made before the guest's first flip, so
 * a fresh window is not left blank through a long boot, carry no guest frame
 * and are deliberately not counted. */
extern "C" unsigned ppu_boot_frames_presented(void)
{
    return (unsigned)g_frames_presented;
}

#ifdef __ANDROID__
/* Tells Android 13 and newer that a frame is due every 33 ms. A frame passes through many threads that are each
 * busy for a short time, so a clock governor sees light work and may keep the cores slow while the frame is late.
 * The target is a little longer than a frame at full speed: then nothing extra is asked for. LBP_PERF_HINT=0: off. */
static int s_game_tid;      /* lbp_game_thread */
static void frame_deadline(void)
{
    static void* session;
    static int (*report)(void*, int64_t);
    static int frames;
    static int64_t last;
    timespec ts;
    clock_gettime(CLOCK_MONOTONIC, &ts);
    const int64_t now = ts.tv_sec * 1000000000ll + ts.tv_nsec, took = now - last;
    last = now;
    if (session && took < 200000000) report(session, took);      /* longer is loading, or a pause */
    if (++frames != 150 && frames != 900) return;                /* soon, and again when the game has made all its threads */
    const char* e = getenv("LBP_PERF_HINT");
    if (e && *e == '0') return;
    std::vector<int32_t> tids = { (int32_t)gettid(), s_game_tid };      /* the drawing thread, which calls this, and the game's */
    if (DIR* d = opendir("/proc/self/task")) {
        while (dirent* t = readdir(d)) {
            char path[64], name[32] = "";
            snprintf(path, sizeof path, "/proc/self/task/%d/comm", atoi(t->d_name));
            FILE* f = atoi(t->d_name) ? fopen(path, "r") : NULL;
            if (!f) continue;
            if (fgets(name, sizeof name, f) && (!strcmp(name, "spurs pm\n") || !strcmp(name, "spurs kernel\n") || !strcmp(name, "spu job\n")))
                tids.push_back(atoi(t->d_name));
            fclose(f);
        }
        closedir(d);
    }
    void* lib = dlopen("libandroid.so", RTLD_NOW);
    auto manager = (void* (*)())dlsym(lib, "APerformanceHint_getManager");
    auto create = (void* (*)(void*, const int32_t*, size_t, int64_t))dlsym(lib, "APerformanceHint_createSession");
    report = (int (*)(void*, int64_t))dlsym(lib, "APerformanceHint_reportActualWorkDuration");
    auto close = (void (*)(void*))dlsym(lib, "APerformanceHint_closeSession");
    if (session && close) close(session);
    void* m = manager && create && report ? manager() : NULL;
    session = m ? create(m, tids.data(), tids.size(), 34000000) : NULL;
    printf("[phone] frame deadline: %s, %d threads\n", session ? "Android knows it" : "not supported here", (int)tids.size());
}
#endif

static void present_guest_frame(void)
{
    rsx_backend_present();
#ifdef __ANDROID__
    frame_deadline();
#endif
    /* This thread increments and guest threads read, so interlocked rather
     * than a volatile ++, which on arm64 is neither atomic nor a fence. */
    InterlockedIncrement(&g_frames_presented);
}

#ifdef __ANDROID__
/* In some runs Android starts this thread on a slow core and leaves it there: 25 -> 19 fps on the Thor. */
static void keep_off_slow_cores(void)
{
    int cap[64], n = 0, slow = INT_MAX;
    for (char path[64]; n < 64; n++) {
        snprintf(path, sizeof path, "/sys/devices/system/cpu/cpu%d/cpu_capacity", n);
        FILE* f = fopen(path, "r");
        if (!f) break;
        const int ok = fscanf(f, "%d", &cap[n]);
        fclose(f);
        if (ok != 1) break;
        if (cap[n] < slow) slow = cap[n];
    }
    DWORD_PTR fast = 0;
    for (int i = 0; i < n; i++) if (cap[i] > slow) fast |= (DWORD_PTR)1 << i;
    if (fast) SetThreadAffinityMask(GetCurrentThread(), fast);   /* 0: all cores alike, or unreadable */
    printf("[android] RSX thread cores: 0x%llX\n", (unsigned long long)fast);
}
#endif

/* The vblank beat, on a thread of its own. The RSX thread made it before: the beats that fell in a long
 * FIFO drain came late and reached the game as one. LBP flips on every second beat, so its frames in First
 * Steps waited 19 ms for one that should have been there already. */
static DWORD WINAPI vblank_clock(LPVOID)
{
    ps3_thread_name("vblank");
    ULONGLONG next_tick = GetTickCount64() * 60;   /* in 1/60 ms: a vblank (59.94 Hz) is exactly 1001 */
    for (;;) {
        const long long early = (long long)(next_tick - GetTickCount64() * 60);
        if (early > 0) { Sleep((DWORD)(early / 60 + 1)); continue; }
        cellGcmTickVBlank();
        cellGcmTickFlip();
        next_tick += early < -240 * 1001 ? 1001 - early : 1001;   /* fell too far behind -- resync */
    }
}

/* LBP calculates its smoke on the SPUs every frame, 75 jobs, also when there is none. func_0019198C is the game's own
 * "is smoke on?"; on a no it skips the jobs, their two pictures, the labels and the draws. Say no while no object is
 * dissolving into smoke, no puff waits and the SPUs' last lists of cells to draw are empty.
 * shortcut: fire and gas emit through a picture the SPUs read as zeros today; when that picture is handed back they must wake this too. */
static bool smoke_needed()
{
    static int idle = 0;                              /* frames in a row with nothing to see */
    uint32_t plane[3];
    bool busy = vm_read32(0x00881C40) < 128;          /* an object dissolves into smoke, 128 frames */
    for (uint32_t p = 0; p < 3; p++) {
        plane[p] = vm_read32(0x00912990 + 4 * p);
        if (!plane[p]) return true;
        if (vm_read32(plane[p] + 0x300 + vm_read32(plane[p] + 0x7E00) * 0x2900 + 0x28C0)) busy = true;   /* puffs waiting */
        for (uint32_t arg = 0x38; arg <= 0x3C; arg += 4) {
            const uint32_t cells = vm_read32(0x009129D0 + 0x60 * p + arg);   /* 1472 16-bit indices, all 0xFFFF = no smoke */
            if (!cells) busy = true;
            for (uint32_t i = 0; i < 2944 && !busy; i += 8) busy = vm_read64(cells + i) != ~0ull;
        }
    }
    if (busy) {
        if (idle >= 30) {
            for (uint32_t p : plane) vm_write32(p + 0x8050, 0);   /* the game's "first run": no scroll from the old camera */
            fprintf(stderr, "[smoke] on\n");
        }
        idle = 0;
    } else if (idle < 30 && ++idle == 30) {
        fprintf(stderr, "[smoke] off\n");
    }
    return idle < 30;
}

/* Called in place of func_0019198C, see CMakeLists.txt. */
void lbp_smoke_on(ppu_context* ctx)
{
    static const char* const wanted = getenv("LBP_SMOKE");      /* the player's choice, Settings.java */
    static const bool never = wanted && *wanted == '0';
    static bool run = true;
    const uint32_t from = (uint32_t)ctx->lr;
    func_0019198C(ctx);
    if (!(uint8_t)ctx->gpr[3]) return;
    if (from == 0x0019D640) run = !never && smoke_needed();      /* once a frame, before the jobs are built */
    /* The other two callers (0x0019BF54, 0x0019BF74) start and draw the dissolving: they wake the smoke up. With smoke off
     * for good they must hear no too: only the smoke counts the dissolving down, so what started would be drawn forever. */
    if (never || (!run && (from == 0x0019D640 || from == 0x0019B034))) ctx->gpr[3] = 0;
}

static DWORD WINAPI frame_clock(LPVOID)
{
    ps3_thread_name("rsx");
#ifdef __ANDROID__
    keep_off_slow_cores();
#endif
    const char* title = getenv("PS3_TITLE");
    if (!title || !*title) title = "ps3recomp";

    int rsx_ok = (rsx_backend_init(WINDOW_WIDTH, WINDOW_HEIGHT, title) == 0);
    fprintf(stderr, "[rsx] %s backend init %s\n", RSX_BACKEND_NAME,
            rsx_ok ? "OK -- window open" : "FAILED");
    ps3_thread_name("rsx");     /* again: SDL's Java side has renamed it */

    CreateThread(NULL, 0, vblank_clock, NULL, 0, NULL);
    unsigned last_flip = 0;

    for (;;) {
        /* Wait on the FIFO kick event, not a flat Sleep(4): the runtime
         * signals it when the guest needs the walker now (a dry fence queue,
         * a ring recycle, and, opted in, an SPU write of put). Nothing kicks:
         * the same 4 ms. GCM_FIFO_KICK=0 restores the plain sleep. */
        cellGcm_fifo_kick_wait(4);
        if (auto poll = port_extension()->frame_poll) poll();

        /* Drain every pass, not only at 60 Hz: titles
         * fence every render pass on a label the drain writes, and one wave of
         * those at 16 ms apiece paces the guest into single-figure frame rates.
         * The real RSX writes them in microseconds. */
        if (rsx_ok) {
            /* Present a pending flip BEFORE draining any further. The flip
             * fires at a get==put frame boundary on the guest thread, so the
             * batch held right now is exactly the completed frame; presenting
             * after the drain races the guest's next-frame writes and shows a
             * mixed one. */
            if (cellGcm_take_flip_pending()) {
                present_guest_frame();
                last_flip = cellGcm_flip_request_count();
            }
            /* LBP has one table that says where each sticker lies in the sticker sheet, copies it to the graphics
             * memory in the command stream and may refill it for the next frame before we got to the copy: all
             * stickers scrambled for a frame. Its own wait for the copy is off. Set every pass, the object can be new. */
            if (const uint32_t settings = vm_read32(0x00917B00)) vm_write8(settings + 0x3A5, 1);
            cellGcm_rsx_process_fifo();

            if (rsx_backend_pump() != 0) {
                rsx_ok = 0;              /* window closed */
                /* ...so quit, as the console's Quit Game does, instead of
                 * leaving the game running with no window. */
                ps3_host_quit("window closed");
                continue;
            }
            /* Present on a guest flip. A present on a fixed clock can catch the
             * drain mid-frame and flash a partial one. Before the first flip
             * present freely, so the window is not blank during boot. */
            /* Take the pending flag too: left set, the next pass presented the same frame again. */
            const int pending = cellGcm_take_flip_pending();
            unsigned fc = cellGcm_flip_request_count();
            if (pending || fc != last_flip) {
                present_guest_frame();
                last_flip = fc;
            } else if (fc == 0) {
                rsx_backend_present();
            }
        }
    }
    return 0;
}

/* ---------------------------------------------------------------------------
 * VFS root
 * -----------------------------------------------------------------------*/
/* Derive the directory holding PS3_GAME from the EBOOT path
 * <root>/PS3_GAME/USRDIR/EBOOT.elf -> <root>. $PS3_VFS_ROOT overrides. */
static char s_vfs_root[1024];

static void derive_vfs_root(const char* eboot)
{
    const char* env = getenv("PS3_VFS_ROOT");
    if (env && *env) { ppu_vfs_root = env; return; }

    strncpy(s_vfs_root, eboot, sizeof s_vfs_root - 1);
    for (char* p = s_vfs_root; *p; p++) if (*p == '\\') *p = '/';
    /* strip EBOOT.elf, USRDIR and PS3_GAME */
    for (int i = 0; i < 3; i++) { char* s = strrchr(s_vfs_root, '/'); if (s) *s = 0; }
    if (!s_vfs_root[0]) strcpy(s_vfs_root, ".");
    ppu_vfs_root = s_vfs_root;
}

/* ---------------------------------------------------------------------------
 * Guest VM
 * -----------------------------------------------------------------------*/
#ifdef _WIN32
/* Demand-paging for the flat VM: reserve the whole 4 GB guest space, which
 * costs no commit, and commit each 64 KB page on first access. Every 32-bit
 * guest offset is then valid, so a garbage guest pointer reads zero instead of
 * killing the process. Faults outside the arena fall through untouched. */
static LONG WINAPI vm_commit_veh(EXCEPTION_POINTERS* ep)
{
    if (ep->ExceptionRecord->ExceptionCode == EXCEPTION_ACCESS_VIOLATION) {
        ULONG_PTR fault = ep->ExceptionRecord->ExceptionInformation[1];
        uintptr_t base  = (uintptr_t)vm_base;
        if (vm_base && fault >= base && fault < base + VM_SIZE) {
            void* page = (void*)(fault & ~(uintptr_t)0xFFFF);
            if (VirtualAlloc(page, 0x10000, MEM_COMMIT, PAGE_READWRITE))
                return EXCEPTION_CONTINUE_EXECUTION;
        }
    }
    return EXCEPTION_CONTINUE_SEARCH;
}
#endif

static bool alloc_guest_vm(void)
{
#ifdef _WIN32
    AddVectoredExceptionHandler(1, vm_commit_veh);
    vm_base = (uint8_t*)VirtualAlloc(NULL, VM_SIZE, MEM_RESERVE, PAGE_READWRITE);
    ppu_vm_size = 0;              /* the whole space is backed; no OOB guard needed */
#else
    /* No vectored exception handlers off Windows, so the arena is mapped up
     * front and lazily backed by the OS: only pages the title touches cost
     * anything. It spans the whole 32-bit space plus the guard, as on Windows.
     * It used to stop below 0xE0000000, but the raw SPU windows (local store
     * and problem-state registers, runtime/spu/spu_raw.c) live from there up.
     * Every load and store a title made into one was reported as an
     * out-of-bounds access and dropped, so a raw SPU was never loaded or
     * started, and sys_raw_spu_create, which clears the registers through
     * vm_base directly, wrote past the end of the mapping. With the whole
     * space backed, ppu_vm_size 0 also gives the loader's bounds check the
     * one-compare fast path Windows already has.
     *
     * mmap, not calloc: vm_commit() hands vm_base + addr to mprotect, which
     * takes page-aligned addresses only. glibc serves an allocation this big
     * from its own mmap chunk and returns a pointer 16 bytes past the page
     * start, so every commit failed with EINVAL and sys_memory_allocate
     * answered ENOMEM to every call. And 4 GB aligned, not merely page
     * aligned: the HLE recovers guest addresses by truncating host pointers
     * to 32 bits, as vm_init() guarantees for the toolkit's own arena (see
     * guest_arena.h). */
    vm_base = guest_arena_map(VM_SIZE);
    ppu_vm_size = 0;              /* the whole space is backed; no OOB guard needed */
    if (vm_base && ((uintptr_t)vm_base & 0xFFFFFFFFu)) {
        fprintf(stderr, "guest arena at %p is not 4 GB aligned\n", (void*)vm_base);
        guest_arena_unmap(vm_base, VM_SIZE);
        vm_base = nullptr;
    }
#endif
    return vm_base != nullptr;
}

/* ---------------------------------------------------------------------------
 * Main
 * -----------------------------------------------------------------------*/
static void harness_guest_caller(uint32_t opd, uint64_t a0, uint64_t a1,
                                 uint64_t a2, uint64_t a3, uint64_t a4,
                                 uint64_t a5, uint64_t a6, uint64_t a7)
{
    ppu_guest_call(opd, a0, a1, a2, a3, a4, a5, a6, a7);
}

/* ---------------------------------------------------------------------------
 * Running the guest
 * -----------------------------------------------------------------------*/
#if defined(__APPLE__)
/* AppKit only runs on the process's main thread. The Metal backend creates
 * its window and pumps its events with dispatch_sync onto the main queue
 * when it is called from any other thread, as it is from the frame clock.
 * With the guest on the main thread nothing ever serviced that queue: the
 * frame clock blocked in its first rsx_backend_init, no vblank or flip was
 * ever delivered and the FIFO never drained. A title that waits for a flip
 * hangs there. So the guest runs on a thread of its own, with the same
 * 256 MB host stack every guest thread gets (sys_ppu_thread.c), and the
 * main thread turns the run loop until ppu_run returns. Headless runs never
 * touch the main queue, which is why CI does not see the difference. */
struct guest_run { uint32_t entry, stack_top; int rc; volatile int done; };

static void* guest_thread(void* arg)
{
    guest_run* g = (guest_run*)arg;
    g->rc = ppu_run(g->entry, g->stack_top);
    __atomic_store_n(&g->done, 1, __ATOMIC_RELEASE);
    CFRunLoopStop(CFRunLoopGetMain());
    return nullptr;
}

static int run_guest(uint32_t entry, uint32_t stack_top)
{
    static guest_run g;
    g.entry = entry; g.stack_top = stack_top; g.rc = 0; g.done = 0;
    pthread_attr_t attr;
    pthread_attr_init(&attr);
    pthread_attr_setstacksize(&attr, 256u * 1024u * 1024u);
    pthread_t th;
    int err = pthread_create(&th, &attr, guest_thread, &g);
    pthread_attr_destroy(&attr);
    if (err != 0) {
        fprintf(stderr, "[boot] could not start the guest thread (%d)\n", err);
        return -1;
    }
    /* Short slices: CFRunLoopStop only ends a run that is already going. */
    while (!__atomic_load_n(&g.done, __ATOMIC_ACQUIRE))
        CFRunLoopRunInMode(kCFRunLoopDefaultMode, 0.05, false);
    pthread_join(th, nullptr);
    return g.rc;
}
#else
static int run_guest(uint32_t entry, uint32_t stack_top) { return ppu_run(entry, stack_top); }
#endif

/* Registered with atexit when an extension has a stop callback; the flag keeps
 * it to one call even if exit is reached twice. */
static void port_extension_stop_once(void)
{
    static std::atomic<bool> stopped{false};
    if (stopped.exchange(true)) return;
    if (auto stop = port_extension()->stop) stop();
}

/* What LBP needs on every platform; a variable that is already set wins. */
static void def(const char* k, const char* v)
{
    if (getenv(k)) return;
#ifdef _WIN32
    _putenv_s(k, v);
#else
    setenv(k, v, 1);
#endif
}

static void lbp_defaults(void)
{
    def("PS3RECOMP_VK_WINDOW", "1");
    def("PS3RECOMP_VK_GUEST_PROGRAMS", "1");
    def("PS3_TITLE", "LittleBigPlanet");
    def("PS3_GAME_BOOT_PATCH", "1");   /* the EBOOT is the 1.30 update's */
    /* LBP's flips wait on label 0x41, which its vblank handler sets every 2nd vblank:
     * honouring the acquire gives 30 fps; skipping it ran the intro movie at 2x. */
    def("GCM_SEMA_ACQUIRE", "1");
    def("GCM_SEMA_ACQUIRE_MS", "2000");
    /* Unbatched, every draw is a submit plus a fence wait: ~1 ms each on Adreno, 400 ms a frame in level. */
    def("VK_DRAW_BATCH", "1");
    /* LBP asks for 8 SPUs per job list (WWS job manager) and clears the count itself. Spending it on
     * admission used it up before the list could run, and a slow idle probe found the work 50 ms later. */
    def("SPURS_IDLE_PROBE", "0");
    /* A dispatch wakes only the worker it is for, not all five. */
    def("PS3RECOMP_SPURS_WORKER_WAKE", "1");
    /* Every DMA command looked up its engine under one lock shared by all SPU threads: a tenth of their time. */
    def("SPU_MFC_LOOKUP_CACHE", "1");
    /* Complete a flip when it executes, not on the next 60 Hz tick; label 0x41 still paces LBP to 30 fps. */
    def("PS3RECOMP_GCM_FLIP_PACING", "adaptive");
    /* LBP stores the put word itself: wake the drawing thread on that store, or it finds the commands up to 4 ms later. */
    def("PS3RECOMP_GCM_PPU_PUT_KICK", "1");
    /* Present without waiting for the GPU: the wait held up the drawing thread twice a frame. */
    def("PS3RECOMP_VK_DIRECT_PRESENT", "1");
    /* LBP reads its 2560x720 depth in ~60 draws a frame, over depth an earlier pass laid down: convert it
     * once a pass, not once a draw (~20 ms of GPU time a frame on Adreno 740). */
    def("PS3RECOMP_ENG_FEEDBACK_PER_PASS", "1");
    /* ps3recomp pretends a camera is attached. With one, LBP writes its picture over the models of Sackboy and the
     * Pod as soon as the Popit opens. */
    def("PS3_CAMERA", "0");
}

#ifdef __ANDROID__
static int lbp_main(int argc, char** argv)   /* SDL_main below runs it on a big-stack thread */
#else
int main(int argc, char** argv)
#endif
{
    if (argc < 2) {
        printf("usage: %s <PPU ELF>\n", argv[0]);
        return 2;
    }

#ifdef _WIN32
#pragma comment(lib, "winmm.lib")
    /* 1 ms timer resolution. The default granularity is about 15.6 ms, which
     * inflates every shorter wait the title makes and throttles the whole
     * thing. POSIX timers are already fine-grained. */
    timeBeginPeriod(1);
    setvbuf(stdout, NULL, _IONBF, 0);   /* unbuffered: do not lose prints on a kill */
#endif

    printf("=== ps3recomp game runner ===\n");

    lbp_defaults();

    /* Build extensions (port_extension.h): null unless one is registered. */
    if (auto prepare = port_extension()->prepare) prepare(argv[1]);

    if (!alloc_guest_vm()) {
        fprintf(stderr, "ERROR: could not allocate the guest address space\n");
        return 1;
    }

    uint32_t entry = ppu_load_elf(argv[1]);
    if (!entry) {
        fprintf(stderr, "ERROR: could not load %s\n", argv[1]);
        return 1;
    }

    derive_vfs_root(argv[1]);
    printf("[boot] VFS root: %s\n", ppu_vfs_root);
    {   /* LBP: TITLE_ID and category from the disc PARAM.SFO (an update SFO is "GD"). */
        char sfo[1100];
        snprintf(sfo, sizeof sfo, "%s/PS3_GAME/PARAM.SFO", ppu_vfs_root);
        cellGame_init_from_paramsfo(sfo);
    }

    ppu_recomp_register();   /* lifted function table -> address map */
    ps3_load_prx_modules();  /* this game's lifted system PRX, if it has any */
    ppu_hle_init();          /* firmware import NID -> HLE handlers */
    ppu_sysprx_register();   /* boot-critical CRT */
    ppu_fs_register();       /* cellFs over the game directory */
    lv2_init_syscalls();     /* the lv2 syscall table */

    /* Install the guest-callback hook, then start the frame clock. It no-ops
     * until the title registers its vblank and flip handlers during init. */
    g_ps3_guest_caller = harness_guest_caller;
    if (auto start = port_extension()->start) start(argv[1]);
    /* stop runs once at process exit, whichever path ends the run. */
    if (port_extension()->stop) std::atexit(port_extension_stop_once);
    CreateThread(NULL, 4u * 1024 * 1024, frame_clock, NULL, 0, NULL);
#ifdef _WIN32
    { extern void ps3_sampler_start(void); ps3_sampler_start(); }   /* PS3_SAMPLE=<ms>, as boot_main.cpp */
#endif

    printf("\n[boot] dispatching entry OPD 0x%08X (stack top 0x%08X)\n\n",
           entry, STACK_TOP);

    /* A title that reads its own stack bounds (to find data its parent left
     * below the top, say) gets the stack it really runs on. */
    g_ppu_main_stack_addr = STACK_TOP - STACK_SIZE;
    g_ppu_main_stack_size = STACK_SIZE;

    int rc = run_guest(entry, STACK_TOP);
    printf("\n[boot] ppu_run returned %d (entry function unwound)\n", rc);

    /* A title that called sys_process_exit never reaches this line: that path
     * ends in the host exit(). Getting here means the entry function returned
     * instead, so hand back the status the guest published if it published
     * one. Returning a hardcoded 0 would report success for a run that never
     * got anywhere. */
    return g_sys_process_exit_called ? (int)g_sys_process_exit_code : 0;
}

#ifdef __ANDROID__
/* ---------------------------------------------------------------------------
 * Android entry. SDLActivity loads libmain.so and calls SDL_main (SDL.h renames
 * main below) on a thread with a small stack; the guest PPU entry runs on the
 * thread that calls lbp_main, so give it 256 MB as -Wl,--stack does on Windows.
 * Files live in the app's external files dir, /sdcard/Android/data/<package>/files,
 * which SDL asks Java for (getExternalFilesDir): disc/, hdd0/, hdd1/, dev_flash/,
 * EBOOT.ELF, and an optional env.txt of KEY=VALUE lines that override the defaults.
 * -----------------------------------------------------------------------*/
#include <SDL.h>
#include <algorithm>
#include <android/log.h>
#include <dirent.h>
#include <dlfcn.h>
#include <jni.h>
#include <pthread.h>
#include <map>
#include <string>
#include <sys/stat.h>
#include <sys/system_properties.h>
#include <unistd.h>
#include <vector>

static FILE* s_log;
static void* lbp_log_pump(void* fdp)   /* stdout+stderr -> log.txt and logcat (tag lbp) */
{
    FILE* in = fdopen((int)(intptr_t)fdp, "r");
    char line[2048];
    while (in && fgets(line, sizeof line, in)) {
        fputs(line, s_log); fflush(s_log);
        __android_log_write(ANDROID_LOG_INFO, "lbp", line);
    }
    return NULL;
}

static long read_number(const char* path)
{
    long v = -1;
    if (FILE* f = fopen(path, "r")) { if (fscanf(f, "%ld", &v) != 1) v = -1; fclose(f); }
    return v;
}

static pthread_mutex_t s_threads_mu = PTHREAD_MUTEX_INITIALIZER;
static std::string s_threads;      /* the busiest of the last 10 s, for Overlay.java */

#ifdef LBP_PGO_GEN
/* First stage of a build that learns from a run: the counters to a file every 20 s, as Android kills the game rather than
 * letting it exit. From RACiT (MIT, github.com/HighDrexler/RACiT). */
extern "C" int __llvm_profile_write_file(void);
extern "C" void __llvm_profile_set_filename(const char*);
extern "C" void __llvm_profile_reset_counters(void);
static void* pgo_write(void* path)
{
    __llvm_profile_set_filename((const char*)path);
    for (;;) {   /* each write adds to the file, so what it holds must not be counted again */
        sleep(20);
        fprintf(stderr, "[pgo] counters written: %d\n", __llvm_profile_write_file());
        __llvm_profile_reset_counters();
    }
    return NULL;
}
#endif
/* What a player's log must tell when the game is slow: which phone, how fast its cores run, whether it is too warm, and
 * which threads have no time left. "gpu_busy" in the frame rate line is the other half. */

static void* phone_log(void*)
{
    char model[PROP_VALUE_MAX] = "?", soc[PROP_VALUE_MAX] = "?", os[PROP_VALUE_MAX] = "?";
    __system_property_get("ro.product.model", model);
    __system_property_get("ro.soc.model", soc);
    __system_property_get("ro.build.version.release", os);
    std::string all;       /* one printf: other threads print too */
    char path[320];
    int cores = 0;
    for (; cores < 64; cores++) {
        snprintf(path, sizeof path, "/sys/devices/system/cpu/cpu%d/cpu_capacity", cores);
        const long cap = read_number(path);
        snprintf(path, sizeof path, "/sys/devices/system/cpu/cpu%d/cpufreq/cpuinfo_max_freq", cores);
        const long khz = read_number(path);
        if (cap < 0 && khz < 0) break;
        all += " " + std::to_string(cap) + "/" + std::to_string(khz / 1000);
    }
    printf("[phone] %s, chip %s, Android %s, cores (capacity/top MHz):%s\n", model, soc, os, all.c_str());
    void* lib = dlopen("libandroid.so", RTLD_NOW);       /* the heat needs Android 11 */
    auto acquire = (void* (*)())dlsym(lib, "AThermal_acquireManager");
    auto status = (int (*)(void*))dlsym(lib, "AThermal_getCurrentThermalStatus");
    void* thermal = acquire && status ? acquire() : NULL;
    std::map<int, long> before;
    for (;;) {
        const time_t t0 = time(NULL);
        sleep(10);
        std::vector<std::pair<long, std::string>> busy;
        std::map<int, long> now;
        if (DIR* d = opendir("/proc/self/task")) {
            while (dirent* e = readdir(d)) {
                const int tid = atoi(e->d_name);
                char line[512], *name, *rest;
                snprintf(path, sizeof path, "/proc/self/task/%d/stat", tid);
                FILE* f = tid ? fopen(path, "r") : NULL;
                if (!f) continue;
                long user, sys;
                if (fgets(line, sizeof line, f) && (name = strchr(line, '(')) && (rest = strrchr(line, ')')) &&
                    sscanf(rest + 1, " %*c %*d %*d %*d %*d %*d %*u %*u %*u %*u %*u %ld %ld", &user, &sys) == 2) {
                    now[tid] = user + sys;
                    *rest = 0;
                    if (before.count(tid)) busy.emplace_back(user + sys - before[tid], tid == s_game_tid ? "ppu main" : name + 1);   /* SDL renames the game's */
                }
                fclose(f);
            }
            closedir(d);
        }
        before.swap(now);
        const long all = sysconf(_SC_CLK_TCK) * std::max<long>(1, time(NULL) - t0);
        std::sort(busy.rbegin(), busy.rend());
        std::string s = "[phone] heat " + (thermal ? std::to_string(status(thermal)) : std::string("?")) + ", MHz";
        for (int i = 0; i < cores; i++) {
            snprintf(path, sizeof path, "/sys/devices/system/cpu/cpu%d/cpufreq/scaling_cur_freq", i);
            s += " " + std::to_string(read_number(path) / 1000);
        }
        std::string threads;
        for (size_t i = 0; i < busy.size() && i < 12; i++) threads += " " + busy[i].second + " " + std::to_string(busy[i].first * 100 / all) + "%";
        printf("%s, busiest threads:%s\n", s.c_str(), threads.c_str());
        pthread_mutex_lock(&s_threads_mu);
        s_threads.clear();
        for (size_t i = 0; i < busy.size() && i < 6; i++) s_threads += busy[i].second + " " + std::to_string(busy[i].first * 100 / all) + "%\n";
        pthread_mutex_unlock(&s_threads_mu);
    }
}

/* TouchPad.java, the on-screen pad. */
extern "C" int  cellPad_gamepad(void);
extern "C" void cellPad_set_touch(unsigned long long state);
extern "C" JNIEXPORT jint JNICALL Java_com_lbp_recomp_TouchPad_nativeGamepad(JNIEnv*, jclass) { return cellPad_gamepad(); }
extern "C" JNIEXPORT void JNICALL Java_com_lbp_recomp_TouchPad_nativeSetTouch(JNIEnv*, jclass, jlong state) { cellPad_set_touch((unsigned long long)state); }

/* Overlay.java, the numbers over the game. */
extern "C" void rsx_vulkan_backend_stats(float out[5]);
extern "C" JNIEXPORT jstring JNICALL Java_com_lbp_recomp_Overlay_nativeStats(JNIEnv* env, jclass, jfloatArray out)
{
    float v[5];
    rsx_vulkan_backend_stats(v);
    env->SetFloatArrayRegion(out, 0, 5, v);
    pthread_mutex_lock(&s_threads_mu);
    const std::string t = s_threads;
    pthread_mutex_unlock(&s_threads_mu);
    return env->NewStringUTF(t.c_str());
}

/* GameState.java, the second screen: a copy of guest memory, which it only reads. The whole guest space is mapped readable. */
extern "C" JNIEXPORT jboolean JNICALL Java_com_lbp_recomp_GameState_nativeRead(JNIEnv* env, jclass, jint at, jbyteArray out, jint count)
{
    const uint32_t a = (uint32_t)at;
    if (!vm_base || a < 0x10000 || count <= 0 || (uint64_t)a + (uint32_t)count > 0x100000000ull || count > env->GetArrayLength(out)) return JNI_FALSE;
    env->SetByteArrayRegion(out, 0, count, (const jbyte*)(vm_base + a));
    return JNI_TRUE;
}

static void* lbp_game_thread(void* argv)
{
    s_game_tid = gettid();
    int rc = lbp_main(2, (char**)argv);
    printf("[android] game returned %d\n", rc);
    return NULL;
}

int main(int, char**)
{
    SDL_SetHint(SDL_HINT_ORIENTATIONS, "LandscapeLeft LandscapeRight");
    const char* b = SDL_AndroidGetExternalStoragePath();
    if (!b) b = SDL_AndroidGetInternalStoragePath();
    if (!b) { __android_log_write(ANDROID_LOG_ERROR, "lbp", "no storage path"); return 1; }
    static char base[512], eboot[600], path[600];
    snprintf(base, sizeof base, "%s", b);
    chdir(base);   /* the runtime writes gamedata/ relative to the working directory */

    snprintf(path, sizeof path, "%s/log.txt", base);
    s_log = fopen(path, "w");
    int fds[2];
    if (s_log && pipe(fds) == 0) {
        dup2(fds[1], 1); dup2(fds[1], 2); close(fds[1]);
        setvbuf(stdout, NULL, _IOLBF, 0); setvbuf(stderr, NULL, _IONBF, 0);
        pthread_t t; pthread_create(&t, NULL, lbp_log_pump, (void*)(intptr_t)fds[0]);
        pthread_create(&t, NULL, phone_log, NULL);
#ifdef LBP_PGO_GEN
        static char prof[600]; snprintf(prof, sizeof prof, "%s/pgo.profraw", base);
        pthread_create(&t, NULL, pgo_write, prof);
#endif
    }

    /* What only Android needs; the rest is in lbp_defaults. overwrite=0 keeps anything already set. */
    struct { const char* k; const char* sub; } dirs[] = {
        {"PS3_VFS_ROOT", "disc"}, {"PS3_HDD0_ROOT", "hdd0"}, {"PS3_HDD1_ROOT", "hdd1"}, {"PS3_DEV_FLASH", "dev_flash"}};
    for (auto& d : dirs) { snprintf(path, sizeof path, "%s/%s", base, d.sub); setenv(d.k, path, 0); }
    /* Shaders built once stay built: 11 s of the tutorial went into building them mid-game. */
    snprintf(path, sizeof path, "%s/shaders", base); mkdir(path, 0700);
    setenv("PS3RECOMP_SPIRV_CACHE", path, 0);
    /* A file of its own for a driver the player chose, so going back to the device's own does not build all again. */
    snprintf(path, sizeof path, "%s/shaders/pipelines%s.bin", base, getenv("PS3RECOMP_VK_DRIVER") ? "-own" : "");
    setenv("PS3RECOMP_VK_PIPELINE_CACHE", path, 0);
    setenv("PS3RECOMP_FULLSCREEN", "1", 0);
    /* SPU floats run natively in the SPU's own rounding mode: same bits as the emulation, about a quarter less SPU time. */
    setenv("SPU_FLOAT_RZ", "1", 0);
    /* LBP gives up on a TV video picture after 1000 sleeps of 30 us. The kernel makes each ~90 us, so a late frame
     * cost 90 ms more, not 30. Not longer sleeps, and not zero or 10 us ones (waits for SPU jobs): those have to
     * give the core away. */
    setenv("PS3RECOMP_USLEEP_SPIN_US", "31", 0);
    setenv("PS3RECOMP_USLEEP_SPIN_MIN_US", "20", 0);
    /* Our log is a pipe, which the runtime reads as "someone captures this": 550 lines a second. */
    setenv("PS3_VERBOSE", "0", 0);
    /* One line a second with the frame rate: what a player's log has to tell. */
    setenv("PS3RECOMP_VK_FPS", "1", 0);
    snprintf(path, sizeof path, "%s/env.txt", base);
    if (FILE* f = fopen(path, "r")) {   /* test switches (PAD_AUTOPRESS=1, ...) without a rebuild */
        char line[1024];
        while (fgets(line, sizeof line, f)) {
            line[strcspn(line, "\r\n")] = 0;
            char* eq = strchr(line, '=');
            if (line[0] == '#' || !eq) continue;
            *eq = 0; setenv(line, eq + 1, 1);
            printf("[android] env.txt: %s=%s\n", line, eq + 1);
        }
        fclose(f);
    }

    snprintf(eboot, sizeof eboot, "%s/EBOOT.ELF", base);
    static char* argv[] = {(char*)"lbp", eboot, NULL};
    pthread_attr_t a; pthread_attr_init(&a);
    pthread_attr_setstacksize(&a, 256u << 20);
    pthread_t t;
    if (pthread_create(&t, &a, lbp_game_thread, argv) != 0) { printf("[android] no game thread\n"); return 1; }
    pthread_join(t, NULL);
    return 0;
}
#endif
