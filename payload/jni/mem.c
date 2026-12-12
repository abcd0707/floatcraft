#include <jni.h>
#include <time.h>
#include <unistd.h>
#include <sys/uio.h>
#include <sys/syscall.h>
#include <errno.h>
#include <stdint.h>
#include <stdlib.h>
#include <string.h>

#ifndef __NR_process_vm_readv
#define __NR_process_vm_readv 270
#endif
#ifndef __NR_process_vm_writev
#define __NR_process_vm_writev 271
#endif

/* 用 process_vm_readv/writev 读写自己进程的内存：
 * 坏地址只会返回错误，不会 SIGSEGV 把宿主打死。 */

JNIEXPORT jint JNICALL
Java_com_inject_Mem_nativeRead(JNIEnv *env, jclass clazz, jlong addr,
                               jbyteArray dst, jint off, jint len) {
    if (len <= 0 || addr <= 0) return 0;
    char *buf = (char *) malloc((size_t) len);
    if (!buf) return -1;
    struct iovec local;
    struct iovec remote;
    local.iov_base = buf;
    local.iov_len = (size_t) len;
    remote.iov_base = (void *) (intptr_t) addr;
    remote.iov_len = (size_t) len;
    long r = syscall(__NR_process_vm_readv, (pid_t) getpid(),
                     &local, 1L, &remote, 1L, 0L);
    int ret;
    if (r < 0) {
        ret = -errno;
    } else {
        ret = (int) r;
        (*env)->SetByteArrayRegion(env, dst, off, ret, (jbyte *) buf);
    }
    free(buf);
    return ret;
}

JNIEXPORT jint JNICALL
Java_com_inject_Mem_nativeWrite(JNIEnv *env, jclass clazz, jlong addr,
                                jbyteArray src, jint off, jint len) {
    if (len <= 0 || addr <= 0) return 0;
    char *buf = (char *) malloc((size_t) len);
    if (!buf) return -1;
    (*env)->GetByteArrayRegion(env, src, off, len, (jbyte *) buf);
    struct iovec local;
    struct iovec remote;
    local.iov_base = buf;
    local.iov_len = (size_t) len;
    remote.iov_base = (void *) (intptr_t) addr;
    remote.iov_len = (size_t) len;
    long r = syscall(__NR_process_vm_writev, (pid_t) getpid(),
                     &local, 1L, &remote, 1L, 0L);
    int ret;
    if (r < 0) {
        ret = -errno;
    } else {
        ret = (int) r;
    }
    free(buf);
    return ret;
}

JNIEXPORT jint JNICALL
Java_com_inject_Mem_nativePid(JNIEnv *env, jclass clazz) {
    (void) env;
    (void) clazz;
    return (jint) getpid();
}

JNIEXPORT jlong JNICALL
Java_com_inject_Mem_nativeWallTime(JNIEnv *env, jclass c) {
    (void) env; (void) c;
    struct timespec ts;
    clock_gettime(CLOCK_REALTIME, &ts);
    return (jlong) ts.tv_sec * 1000LL + (jlong) (ts.tv_nsec / 1000000);
}
