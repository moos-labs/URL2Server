package com.mooslabs.url2server

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PathsTest {
    @Test fun normalizeDirAlwaysTrailingSlash() {
        assertEquals("/", Paths.normalizeDir(""))
        assertEquals("/", Paths.normalizeDir("/"))
        assertEquals("/samba/", Paths.normalizeDir("/samba"))
        assertEquals("/samba/", Paths.normalizeDir("samba"))
        assertEquals("/a/b/", Paths.normalizeDir("//a//b"))
        assertEquals("/a/b/", Paths.normalizeDir("/a/b/"))
    }

    @Test fun joinAndParent() {
        assertEquals("/samba/Movies/", Paths.joinDir("/samba", "Movies"))
        assertEquals("/samba/Movies/", Paths.joinDir("/samba/", "/Movies/"))
        assertEquals("/samba/movie.mkv", Paths.joinFile("/samba", "movie.mkv"))
        assertEquals("/samba/", Paths.parentDir("/samba/Movies"))
        assertEquals("/", Paths.parentDir("/samba/"))
        assertEquals("/", Paths.parentDir("/"))
    }

    @Test fun smbUrlBuilding() {
        // Regression: directory without trailing slash broke jcifs.
        assertEquals("smb://192.168.1.1/samba/",
            Paths.smbUrl("192.168.1.1", 445, "/samba", isDir = true))
        assertEquals("smb://192.168.1.1/samba/",
            Paths.smbUrl("192.168.1.1", 445, "samba", isDir = true))
        assertEquals("smb://192.168.1.1:1445/samba/file.mkv",
            Paths.smbUrl("192.168.1.1", 1445, "/samba/file.mkv", isDir = false))
        assertEquals("smb://192.168.1.1/",
            Paths.smbUrl("192.168.1.1", 445, "", isDir = true))
    }

    @Test fun filenameDerivation() {
        assertEquals("movie.mkv",
            Paths.filenameFromContentDisposition("attachment; filename=\"movie.mkv\""))
        assertEquals("my movie.mkv",
            Paths.filenameFromContentDisposition("attachment; filename*=UTF-8''my%20movie.mkv"))
        assertEquals("file.zip", Paths.filenameFromUrlPath("/dl/file.zip"))
        assertEquals("a b.zip", Paths.filenameFromUrlPath("/dl/a%20b.zip"))
        assertNull(Paths.filenameFromUrlPath("/dl/"))
        assertEquals("fallback",
            Paths.deriveFilename(null, "/", { "fallback" }))
        assertEquals("cd.mkv",
            Paths.deriveFilename("attachment; filename=cd.mkv", "/x/other.mkv", { "fb" }))
    }

    @Test fun autoRename() {
        assertEquals("movie.mkv", Paths.renamed("movie.mkv", 0))
        assertEquals("movie (1).mkv", Paths.renamed("movie.mkv", 1))
        assertEquals("archive (2)", Paths.renamed("archive", 2))
    }
}

class FmtTest {
    @Test fun barRightTransferredPlusArrowOnly() {
        // No repeated total; down arrow receiving, up arrow sending.
        assertEquals("59.2 MB ⟱", Fmt.barRight(62_100_000, upload = false))
        assertEquals("59.2 MB ⟰", Fmt.barRight(62_100_000, upload = true))
        assertEquals("0 B ⟱", Fmt.barRight(0, upload = false))
    }
    @Test fun notifTitleAvgPercent() {
        assertEquals(42, Fmt.avgPct(42, 42, 100))
        assertEquals(71, Fmt.avgPct(100, 42, 100))
        assertEquals(0, Fmt.avgPct(0, 0, -1))
        assertEquals("42% movie.mkv", Fmt.notifTitle(42, 42, 100, "movie.mkv"))
        assertEquals("movie.mkv", Fmt.notifTitle(0, 0, -1, "movie.mkv"))
    }
    @Test fun notifProgressArrows() {
        assertEquals("⟱6% ⟰6%", Fmt.notifProgress(6, 6, 100))
        assertEquals("⟱100% ⟰42%", Fmt.notifProgress(100, 42, 100))
        assertEquals("⟱—% ⟰—%", Fmt.notifProgress(0, 0, -1))
    }
}
