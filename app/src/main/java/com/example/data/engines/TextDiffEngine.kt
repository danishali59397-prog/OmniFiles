package com.example.data.engines

import java.io.File

enum class DiffType { SAME, ADDED, REMOVED }

data class DiffLine(
    val type: DiffType,
    val leftLineNum: Int?,
    val rightLineNum: Int?,
    val text: String
)

data class DiffResult(
    val lines: List<DiffLine>,
    val addedCount: Int,
    val removedCount: Int,
    val changeIndices: List<Int>,
    val wasTruncated: Boolean = false
)

/**
 * Pure-JVM LCS-based text/code diff engine (unit-tested).
 * Caps line window safely to prevent OOM on giant files.
 */
object TextDiffEngine {
    const val MAX_DIFF_LINES = 800

    fun diffFiles(leftFile: File, rightFile: File): DiffResult {
        val leftLines = readCappedLines(leftFile, MAX_DIFF_LINES)
        val rightLines = readCappedLines(rightFile, MAX_DIFF_LINES)
        val truncated = leftLines.second || rightLines.second
        val base = diffLines(leftLines.first, rightLines.first)
        return base.copy(wasTruncated = truncated)
    }

    private fun readCappedLines(file: File, maxLines: Int): Pair<List<String>, Boolean> {
        val list = ArrayList<String>()
        var truncated = false
        file.bufferedReader().useLines { seq ->
            for (line in seq) {
                if (list.size >= maxLines) {
                    truncated = true
                    break
                }
                list.add(line)
            }
        }
        return list to truncated
    }

    fun diffLines(left: List<String>, right: List<String>): DiffResult {
        val n = left.size
        val m = right.size
        val dp = Array(n + 1) { IntArray(m + 1) }

        for (i in n - 1 downTo 0) {
            for (j in m - 1 downTo 0) {
                dp[i][j] = if (left[i] == right[j]) {
                    dp[i + 1][j + 1] + 1
                } else {
                    maxOf(dp[i + 1][j], dp[i][j + 1])
                }
            }
        }

        val out = ArrayList<DiffLine>(maxOf(n, m))
        val changeIndices = ArrayList<Int>()
        var i = 0
        var j = 0
        var added = 0
        var removed = 0

        while (i < n && j < m) {
            if (left[i] == right[j]) {
                out.add(DiffLine(DiffType.SAME, i + 1, j + 1, left[i]))
                i++
                j++
            } else if (dp[i + 1][j] >= dp[i][j + 1]) {
                changeIndices.add(out.size)
                out.add(DiffLine(DiffType.REMOVED, i + 1, null, left[i]))
                removed++
                i++
            } else {
                changeIndices.add(out.size)
                out.add(DiffLine(DiffType.ADDED, null, j + 1, right[j]))
                added++
                j++
            }
        }
        while (i < n) {
            changeIndices.add(out.size)
            out.add(DiffLine(DiffType.REMOVED, i + 1, null, left[i]))
            removed++
            i++
        }
        while (j < m) {
            changeIndices.add(out.size)
            out.add(DiffLine(DiffType.ADDED, null, j + 1, right[j]))
            added++
            j++
        }

        return DiffResult(out, added, removed, changeIndices)
    }
}
