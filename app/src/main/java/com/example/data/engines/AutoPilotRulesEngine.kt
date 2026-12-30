package com.example.data.engines

import com.example.data.model.FileItem
import com.example.utils.FormatUtils
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class AutoPilotRule(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val sourceDir: String,
    val targetDir: String,
    val extensionFilter: String, // e.g. "apk" or "pdf,docx"
    val minAgeDays: Int = 0
)

data class AutoPilotMove(
    val ruleName: String,
    val sourcePath: String,
    val targetPath: String,
    val fileName: String
)

/**
 * Pure-JVM Smart Auto-Pilot Rules Engine (manual 1-tap run — zero background daemons).
 */
object AutoPilotRulesEngine {

    fun buildDryRun(rules: List<AutoPilotRule>, nowMs: Long = System.currentTimeMillis()): List<AutoPilotMove> {
        val moves = mutableListOf<AutoPilotMove>()
        val claimed = mutableSetOf<String>()

        for (rule in rules) {
            val srcDir = File(rule.sourceDir)
            if (!srcDir.exists() || !srcDir.isDirectory) continue
            val exts = rule.extensionFilter
                .split(',')
                .map { it.trim().lowercase().removePrefix(".") }
                .filter { it.isNotEmpty() }
                .toSet()
            val ageCutoff = if (rule.minAgeDays > 0) nowMs - rule.minAgeDays * 86_400_000L else Long.MAX_VALUE

            srcDir.listFiles()?.forEach { file ->
                if (!file.isFile || file.name.startsWith(".")) return@forEach
                if (file.absolutePath in claimed) return@forEach
                val ext = file.extension.lowercase()
                if (exts.isNotEmpty() && ext !in exts) return@forEach
                if (rule.minAgeDays > 0 && file.lastModified() > ageCutoff) return@forEach

                val target = "${rule.targetDir.trimEnd('/')}/${file.name}"
                if (File(target).absolutePath == file.absolutePath) return@forEach
                claimed.add(file.absolutePath)
                moves.add(AutoPilotMove(rule.name, file.absolutePath, target, file.name))
            }
        }
        return moves
    }

    fun execute(moves: List<AutoPilotMove>): List<Pair<String, String>> {
        val applied = mutableListOf<Pair<String, String>>()
        moves.forEach { move ->
            val src = File(move.sourcePath)
            if (!src.exists()) return@forEach
            val targetParent = File(move.targetPath).parentFile ?: return@forEach
            targetParent.mkdirs()
            val dstPath = FormatUtils.autoRenamePath(targetParent.absolutePath, src.name) { File(it).exists() }
            val dst = File(dstPath)
            if (src.renameTo(dst)) {
                applied.add(src.absolutePath to dst.absolutePath)
            }
        }
        return applied
    }

    fun undo(appliedMoves: List<Pair<String, String>>): Int {
        var restored = 0
        appliedMoves.reversed().forEach { (src, dst) ->
            val moved = File(dst)
            val original = File(src)
            if (moved.exists()) {
                original.parentFile?.mkdirs()
                if (moved.renameTo(original)) restored++
            }
        }
        return restored
    }

    fun serializeRules(rules: List<AutoPilotRule>): String {
        val arr = JSONArray()
        rules.forEach { r ->
            arr.put(JSONObject().apply {
                put("id", r.id)
                put("name", r.name)
                put("sourceDir", r.sourceDir)
                put("targetDir", r.targetDir)
                put("extensionFilter", r.extensionFilter)
                put("minAgeDays", r.minAgeDays)
            })
        }
        return arr.toString()
    }

    fun deserializeRules(raw: String?): List<AutoPilotRule> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                AutoPilotRule(
                    id = o.getString("id"),
                    name = o.getString("name"),
                    sourceDir = o.getString("sourceDir"),
                    targetDir = o.getString("targetDir"),
                    extensionFilter = o.optString("extensionFilter", ""),
                    minAgeDays = o.optInt("minAgeDays", 0)
                )
            }
        }.getOrDefault(emptyList())
    }

    fun defaultRules(internalRoot: String): List<AutoPilotRule> = listOf(
        AutoPilotRule(
            name = "Move APKs to Downloads/APKs",
            sourceDir = "$internalRoot/Download",
            targetDir = "$internalRoot/Download/APKs",
            extensionFilter = "apk,xapk,apks",
            minAgeDays = 0
        ),
        AutoPilotRule(
            name = "Archive PDFs older than 30 days",
            sourceDir = "$internalRoot/Download",
            targetDir = "$internalRoot/Documents/Archive",
            extensionFilter = "pdf",
            minAgeDays = 30
        )
    )
}
