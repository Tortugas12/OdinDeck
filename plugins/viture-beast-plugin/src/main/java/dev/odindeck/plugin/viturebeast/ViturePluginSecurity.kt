package dev.odindeck.plugin.viturebeast

import android.app.Service
import android.content.pm.PackageManager
import android.os.Binder
import android.os.Process

internal fun Service.requireSameSignatureCaller() {
    val callingUid = Binder.getCallingUid()
    if (callingUid == Process.myUid()) return
    val match = packageManager.checkSignatures(Process.myUid(), callingUid)
    if (match != PackageManager.SIGNATURE_MATCH) {
        throw SecurityException("Caller UID $callingUid does not match plugin signing certificate")
    }
}
