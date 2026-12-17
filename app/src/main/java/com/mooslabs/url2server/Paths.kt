package com.mooslabs.url2server

import java.net.URLDecoder

/** Pure path/URL logic — unit-tested, no Android dependencies. */
object Paths {
    /** Directory path always: leading '/', single slashes, trailing '/'. "" -> "/" */
    fun normalizeDir(path: String): String {
        var p = path.trim().replace('\\', '/')
        if (p.isEmpty()) return "/"
        if (!p.startsWith("/")) p = "/$p"
        p = p.replace(Regex("/+"), "/")
        if (!p.endsWith("/")) p += "/"
        return p
    }

    fun joinDir(base: String, name: String): String =
        normalizeDir(normalizeDir(base) + name.trim().trim('/'))

    fun joinFile(base: String, filename: String): String =
        normalizeDir(base) + filename.trim().trimStart('/')

    fun parentDir(path: String): String {
        val p = normalizeDir(path).trimEnd('/')
        if (p.isEmpty()) return "/"
        val parent = p.substringBeforeLast('/', "")
        return normalizeDir(parent.ifEmpty { "/" })
    }

    /** SMB URL for jcifs: smb://host[:port]/share/dir/ (dir) or .../file */
    fun smbUrl(host: String, port: Int, path: String, isDir: Boolean): String {
        val p = if (isDir) normalizeDir(path)
            else if (path.startsWith("/")) path else "/$path"
        val portPart = if (port == 445) "" else ":$port"
        return "smb://${host.trim()}$portPart$p"
    }

    fun filenameFromContentDisposition(cd: String?): String? {
        if (cd.isNullOrBlank()) return null
        val m = Regex("""filename\*?=(?:UTF-8'')?"?([^";]+)"?""", RegexOption.IGNORE_CASE)
            .find(cd) ?: return null
        val name = runCatching { URLDecoder.decode(m.groupValues[1].trim(), "UTF-8") }
            .getOrDefault(m.groupValues[1].trim())
        return name.substringAfterLast('/').substringAfterLast('\\').ifBlank { null }
    }

    fun filenameFromUrlPath(urlPath: String?): String? {
        val last = urlPath?.substringAfterLast('/')?.trim().orEmpty()
        if (last.isBlank()) return null
        val decoded = runCatching { URLDecoder.decode(last, "UTF-8") }.getOrDefault(last)
        return decoded.ifBlank { null }
    }

    fun deriveFilename(contentDisposition: String?, finalUrlPath: String?,
                       fallback: () -> String): String =
        filenameFromContentDisposition(contentDisposition)
            ?: filenameFromUrlPath(finalUrlPath)
            ?: fallback()

    fun renamed(filename: String, index: Int): String {
        if (index <= 0) return filename
        val dot = filename.lastIndexOf('.')
        return if (dot > 0) "${filename.substring(0, dot)} ($index)${filename.substring(dot)}"
            else "$filename ($index)"
    }
}
