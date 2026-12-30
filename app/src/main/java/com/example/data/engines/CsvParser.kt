package com.example.data.engines

/**
 * Pure-JVM RFC-compatible CSV/TSV line parser (unit-tested).
 */
object CsvParser {
    fun parseLine(line: String, delimiter: Char = ','): List<String> {
        val cells = ArrayList<String>()
        val sb = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                c == '"' -> {
                    if (inQuotes && i + 1 < line.length && line[i + 1] == '"') {
                        sb.append('"')
                        i++
                    } else {
                        inQuotes = !inQuotes
                    }
                }
                c == delimiter && !inQuotes -> {
                    cells.add(sb.toString())
                    sb.setLength(0)
                }
                else -> sb.append(c)
            }
            i++
        }
        cells.add(sb.toString())
        return cells
    }

    fun delimiterForFile(fileName: String): Char =
        if (fileName.lowercase().endsWith(".tsv")) '\t' else ','
}
