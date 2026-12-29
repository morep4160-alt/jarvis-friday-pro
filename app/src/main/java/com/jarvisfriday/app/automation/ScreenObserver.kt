package com.jarvisfriday.app.automation

import android.graphics.Rect
import android.os.Build
import android.view.accessibility.AccessibilityNodeInfo
import com.jarvisfriday.app.model.ScreenNodeInfo
import com.jarvisfriday.app.model.ScreenSnapshot
import org.json.JSONArray
import org.json.JSONObject

class ScreenObserver {

    fun capture(root: AccessibilityNodeInfo?, fallbackPackage: String): ScreenSnapshot {
        val pkg = root?.packageName?.toString()?.takeIf { it.isNotBlank() } ?: fallbackPackage
        if (SensitiveScreenGuard.isSensitivePackage(pkg)) {
            return ScreenSnapshot(
                packageName = pkg,
                nodes = emptyList(),
                compactJson = "[]",
                isSensitiveBlocked = true,
                sensitiveReason = "Ye payment ya banking screen hai. Safety ke liye PIN, OTP aur payment aap khud complete karo."
            )
        }
        if (root == null) {
            return ScreenSnapshot(
                packageName = pkg,
                nodes = emptyList(),
                compactJson = "[]",
                isSensitiveBlocked = false
            )
        }

        val collected = ArrayList<ScreenNodeInfo>(60)
        val jsonArray = JSONArray()
        val rect = Rect()
        val stack = ArrayDeque<AccessibilityNodeInfo>()
        stack.addLast(root)
        var nextId = 1
        var sawPasswordOrSensitive = false

        while (stack.isNotEmpty() && collected.size < MAX_NODES) {
            val node = stack.removeLast()
            for (i in node.childCount - 1 downTo 0) {
                node.getChild(i)?.let { stack.addLast(it) }
            }

            if (!node.isVisibleToUser) continue

            val text = node.text?.toString()?.trim().orEmpty()
            val desc = node.contentDescription?.toString()?.trim().orEmpty()
            val hint = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                node.hintText?.toString()?.trim().orEmpty()
            } else {
                ""
            }
            val label = when {
                text.isNotBlank() -> text
                desc.isNotBlank() -> desc
                else -> hint
            }.take(80)

            val isEditable = node.isEditable || node.className?.toString() == "android.widget.EditText"
            val isClickable = node.isClickable
            val isScrollable = node.isScrollable
            val isPassword = node.isPassword

            if (isPassword && node.isFocused) {
                sawPasswordOrSensitive = true
            }
            if (SensitiveScreenGuard.isSensitiveField(label, isPassword) && isEditable) {
                sawPasswordOrSensitive = true
            }

            val interesting = isEditable || isClickable || isScrollable || label.isNotBlank()
            if (!interesting) continue

            node.getBoundsInScreen(rect)
            if (rect.width() <= 0 || rect.height() <= 0) continue

            val shortId = node.viewIdResourceName?.substringAfter(":id/", "").orEmpty()
            val boundsStr = "${rect.left},${rect.top},${rect.right},${rect.bottom}"
            val info = ScreenNodeInfo(
                nodeId = nextId,
                resourceId = shortId,
                label = label,
                isEditable = isEditable,
                isClickable = isClickable,
                isScrollable = isScrollable,
                isPassword = isPassword,
                bounds = boundsStr,
                node = node
            )
            collected.add(info)

            jsonArray.put(
                JSONObject()
                    .put("id", nextId)
                    .put("rid", shortId)
                    .put("txt", label)
                    .put("ed", isEditable)
                    .put("clk", isClickable)
                    .put("scr", isScrollable)
                    .put("pwd", isPassword)
                    .put("b", boundsStr)
            )
            nextId++
        }

        return ScreenSnapshot(
            packageName = pkg,
            nodes = collected,
            compactJson = jsonArray.toString(),
            isSensitiveBlocked = sawPasswordOrSensitive,
            sensitiveReason = if (sawPasswordOrSensitive) {
                "Password, OTP ya PIN field screen par hai. Safety ke liye ise aap khud bharo."
            } else {
                ""
            }
        )
    }

    companion object {
        private const val MAX_NODES = 60
    }
}
