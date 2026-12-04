package dev.odindeck.plugin.viturebeast

import android.app.Activity
import android.content.Intent
import android.os.Bundle

/**
 * Invisible USB-attach trampoline so Android displays the "Always open VITURE Beast XR Plugin"
 * checkbox once and persists USB host permission across replugs and reboots.
 */
class UsbAttachTrampolineActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        sendBroadcast(
            Intent(ACTION_USB_ATTACHED_PING).apply {
                setPackage(packageName)
            },
        )
        finish()
    }

    companion object {
        const val ACTION_USB_ATTACHED_PING = "dev.odindeck.plugin.viturebeast.USB_ATTACHED_PING"
    }
}
