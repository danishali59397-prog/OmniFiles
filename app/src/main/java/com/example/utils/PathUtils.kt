package com.example.utils

import java.io.File

data class BreadcrumbSegment(
    val label: String,
    val targetPath: String
)

/**
 * Pure-JVM human-friendly breadcrumb formatter (unit-tested).
 * Maps `/storage/emulated/0/Alarms/foo` -> `Internal > Alarms > foo`.
 */
object PathUtils {
    fun humanBreadcrumbs(path: String, internalRoot: String): List<BreadcrumbSegment> {
        val cleanRoot = internalRoot.trimEnd('/')
        val cleanPath = path.trimEnd('/')
        if (cleanPath.isEmpty() || cleanPath == cleanRoot) {
            return listOf(BreadcrumbSegment("Internal", cleanRoot.ifEmpty { "/" }))
        }
        if (cleanPath.startsWith("$cleanRoot/")) {
            val relative = cleanPath.removePrefix("$cleanRoot/").split('/').filter { it.isNotBlank() }
            val result = mutableListOf(BreadcrumbSegment("Internal", cleanRoot))
            var acc = cleanRoot
            relative.forEach { part ->
                acc = "$acc/$part"
                result.add(BreadcrumbSegment(part, acc))
            }
            return result
        }
        // Fallback for SD card / external mount points
        val parts = cleanPath.split('/').filter { it.isNotBlank() }
        var acc = ""
        return parts.mapIndexed { idx, p ->
            acc += "/$p"
            val label = if (idx == 1 && parts.firstOrNull() == "storage") p else p
            BreadcrumbSegment(label, acc)
        }
    }

    fun parentPath(path: String, fallbackRoot: String): String {
        val clean = path.trimEnd('/')
        val cleanRoot = fallbackRoot.trimEnd('/')
        if (clean == cleanRoot || clean.isEmpty()) return cleanRoot
        val parent = File(clean).parentFile?.absolutePath ?: return cleanRoot
        return if (parent.length < cleanRoot.length && clean.startsWith(cleanRoot)) cleanRoot else parent
    }
}
