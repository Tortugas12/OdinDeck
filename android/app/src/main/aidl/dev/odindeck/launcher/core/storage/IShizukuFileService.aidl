package dev.odindeck.launcher.core.storage;

import android.os.ParcelFileDescriptor;

interface IShizukuFileService {
    void destroy() = 16777114;
    boolean exists(String path) = 1;
    long lastModified(String path) = 2;
    ParcelFileDescriptor openRead(String path) = 3;
    boolean writeFromFdAtomically(String destPath, in ParcelFileDescriptor inputFd) = 4;
    boolean deleteRecursively(String path) = 5;
    String queryResumedActivities() = 6;
    boolean forceStopPackage(String packageName) = 7;
    String queryImeStatus() = 8;
}
