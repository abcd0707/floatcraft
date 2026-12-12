#include <jni.h>
struct timeval { long tv_sec; long tv_usec; };

/* 32 位（armv7）版本：不链接 libc，只用内联 svc 直接发系统调用。
 * 好处：不需要 arm 的 libc.so / libclang_rt.builtins，-nostdlib 就能编出来。 */

#define NR_process_vm_readv 376
#define NR_process_vm_writev 377
#define NR_getpid 20

typedef struct {
    void *base;
    unsigned int len;
} iov_t;

static long sc(long n, long a1, long a2, long a3, long a4, long a5, long a6) {
    register long r0 __asm__("r0") = a1;
    register long r1 __asm__("r1") = a2;
    register long r2 __asm__("r2") = a3;
    register long r3 __asm__("r3") = a4;
    register long r4 __asm__("r4") = a5;
    register long r5 __asm__("r5") = a6;
    register long r7 __asm__("r7") = n;
    __asm__ volatile("svc #0"
    : "+r"(r0)
    : "r"(r1), "r"(r2), "r"(r3), "r"(r4), "r"(r5), "r"(r7)
    : "memory");
    return r0;
}

static long pid(void) {
    return sc(NR_getpid, 0, 0, 0, 0, 0, 0);
}

JNIEXPORT jint JNICALL
Java_com_inject_Mem_nativeRead(JNIEnv *env, jclass c, jlong addr, jbyteArray dst, jint off, jint len) {
    if (len <= 0 || addr == 0) return 0;
    jbyte *p = (*env)->GetByteArrayElements(env, dst, 0);
    if (p == 0) return -1;
    iov_t local;
    iov_t remote;
    local.base = p + off;
    local.len = (unsigned int) len;
    remote.base = (void *) (unsigned int) addr;
    remote.len = (unsigned int) len;
    long r = sc(NR_process_vm_readv, pid(), (long) &local, 1, (long) &remote, 1, 0);
    (*env)->ReleaseByteArrayElements(env, dst, p, r > 0 ? 0 : JNI_ABORT);
    return (jint) (r < 0 ? -1 : r);
}

JNIEXPORT jint JNICALL
Java_com_inject_Mem_nativeWrite(JNIEnv *env, jclass c, jlong addr, jbyteArray src, jint off, jint len) {
    if (len <= 0 || addr == 0) return 0;
    jbyte *p = (*env)->GetByteArrayElements(env, src, 0);
    if (p == 0) return -1;
    iov_t local;
    iov_t remote;
    local.base = p + off;
    local.len = (unsigned int) len;
    remote.base = (void *) (unsigned int) addr;
    remote.len = (unsigned int) len;
    long r = sc(NR_process_vm_writev, pid(), (long) &local, 1, (long) &remote, 1, 0);
    (*env)->ReleaseByteArrayElements(env, src, p, JNI_ABORT);
    return (jint) (r < 0 ? -1 : r);
}

JNIEXPORT jint JNICALL
Java_com_inject_Mem_nativePid(JNIEnv *env, jclass c) {
    (void) env;
    (void) c;
    return (jint) pid();
}

JNIEXPORT jlong JNICALL
Java_com_inject_Mem_nativeWallTime(JNIEnv *env, jclass c) {
    (void) env; (void) c;
    struct timeval tv;
    /* sys_gettimeofday on ARM EABI = 78 */
    long r = sc(78, (long) &tv, 0, 0, 0, 0, 0);
    if (r != 0) return 0;
    return (jlong) tv.tv_sec * 1000LL + (jlong) (tv.tv_usec / 1000);
}
