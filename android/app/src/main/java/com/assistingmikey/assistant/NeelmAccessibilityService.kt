package com.assistingmikey.assistant

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.os.Bundle
import java.util.Locale

class NeelmAccessibilityService : AccessibilityService() {
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    override fun onServiceConnected() {
        instance = this
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }

    private fun instagramRoot(): AccessibilityNodeInfo? {
        val root = rootInActiveWindow ?: return null
        return if (root.packageName?.toString() == INSTAGRAM_PACKAGE) root else null
    }

    private fun findNode(root: AccessibilityNodeInfo, target: String): AccessibilityNodeInfo? {
        val wanted = target.trim().lowercase(Locale.ROOT)
        if (wanted.isEmpty()) return null
        val ownText = root.text?.toString().orEmpty().lowercase(Locale.ROOT)
        val ownDescription = root.contentDescription?.toString().orEmpty().lowercase(Locale.ROOT)
        if (ownText == wanted || ownDescription == wanted ||
            ownText.contains(wanted) || ownDescription.contains(wanted)) return root
        for (i in 0 until root.childCount) {
            val child = root.getChild(i) ?: continue
            val found = findNode(child, wanted)
            if (found != null) return found
        }
        return null
    }

    private fun clickNode(node: AccessibilityNodeInfo): Boolean {
        if (node.isClickable) return node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        val parent = node.parent ?: return false
        return clickNode(parent)
    }

    companion object {
        private const val INSTAGRAM_PACKAGE = "com.instagram.android"
        @Volatile private var instance: NeelmAccessibilityService? = null

        fun isEnabled(context: Context): Boolean {
            val expected = ComponentName(context, NeelmAccessibilityService::class.java)
            val enabled = Settings.Secure.getString(
                context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ).orEmpty()
            return enabled.split(':').any {
                ComponentName.unflattenFromString(it) == expected
            }
        }

        fun tapInstagramLabel(label: String): Boolean {
            val service = instance ?: return false
            val safeLabel = label.trim()
            if (safeLabel.isEmpty() || safeLabel.length > 80) return false
            val blocked = setOf("send", "share", "post", "delete", "call", "video call", "follow")
            if (safeLabel.lowercase(Locale.ROOT) in blocked) return false
            val root = service.instagramRoot() ?: return false
            val node = service.findNode(root, safeLabel) ?: return false
            return service.clickNode(node)
        }

        fun typeInstagramText(value: String): Boolean {
            val service = instance ?: return false
            if (value.length > 2000) return false
            val root = service.instagramRoot() ?: return false
            val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return false
            if (!focused.isEditable) return false
            val args = Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value)
            }
            return focused.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        }
    }
}
