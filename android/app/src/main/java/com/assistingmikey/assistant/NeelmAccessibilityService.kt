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
        if (!root.isVisibleToUser || !root.isEnabled) return null

        val ownText = root.text?.toString()?.trim()?.lowercase(Locale.ROOT).orEmpty()
        val ownDescription = root.contentDescription?.toString()?.trim()?.lowercase(Locale.ROOT).orEmpty()
        // Exact matching avoids tapping a different result that merely contains the requested name.
        if (ownText == wanted || ownDescription == wanted) return root

        for (i in 0 until root.childCount) {
            val child = root.getChild(i) ?: continue
            val found = findNode(child, wanted)
            if (found != null) return found
        }
        return null
    }

    private fun clickNode(node: AccessibilityNodeInfo): Boolean {
        var current: AccessibilityNodeInfo? = node
        // Only climb a few levels to a real clickable control; never click the whole screen/root.
        repeat(5) {
            val candidate = current ?: return false
            if (candidate.isVisibleToUser && candidate.isEnabled && candidate.isClickable) {
                return candidate.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            }
            current = candidate.parent
        }
        return false
    }

    private fun hasExactLabel(root: AccessibilityNodeInfo, labels: Set<String>): Boolean {
        if (!root.isVisibleToUser) return false
        val text = root.text?.toString()?.trim()?.lowercase(Locale.ROOT).orEmpty()
        val description = root.contentDescription?.toString()?.trim()?.lowercase(Locale.ROOT).orEmpty()
        if (text in labels || description in labels) return true
        for (i in 0 until root.childCount) {
            val child = root.getChild(i) ?: continue
            if (hasExactLabel(child, labels)) return true
        }
        return false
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
            val normalizedLabel = safeLabel.lowercase(Locale.ROOT)
            val blockedActions = setOf("send", "share", "post", "delete", "call", "video call", "follow")
            if (blockedActions.any { action -> normalizedLabel == action || normalizedLabel.contains(action) }) return false
            val root = service.instagramRoot() ?: return false
            val node = service.findNode(root, safeLabel) ?: return false
            return service.clickNode(node)
        }

        /**
         * Opens a chat only from Instagram's visible inbox. The exact contact label must
         * already be on screen; this deliberately does not search profiles or guess a row.
         */
        fun openInstagramChat(name: String): Boolean {
            val service = instance ?: return false
            val safeName = name.trim()
            if (safeName.isEmpty() || safeName.length > 80) return false
            val root = service.instagramRoot() ?: return false
            val inboxMarkers = setOf("messages", "chats", "primary", "general")
            if (!service.hasExactLabel(root, inboxMarkers)) return false
            val node = service.findNode(root, safeName) ?: return false
            return service.clickNode(node)
        }

        fun typeInstagramText(value: String): Boolean {
            val service = instance ?: return false
            if (value.length > 2000) return false
            val root = service.instagramRoot() ?: return false
            val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return false
            if (!focused.isEditable || focused.isPassword) return false

            // Only populate a clearly identified message/reply composer. Do not type into
            // Instagram search, captions, comments, login fields or arbitrary focused inputs.
            val fieldHint = focused.hintText?.toString().orEmpty()
            val fieldDescription = focused.contentDescription?.toString().orEmpty()
            val fieldLabel = "$fieldHint $fieldDescription".lowercase(Locale.ROOT)
            if ("message" !in fieldLabel && "reply" !in fieldLabel) return false

            val args = Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value)
            }
            return focused.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        }
    }
}
