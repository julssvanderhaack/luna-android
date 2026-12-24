package io.github.julssvanderhaack.luna.fs

/**
 * What a file is for the cards and the line icons of desktop Luna (its mime.rs): it tells apart
 * some things that are all the same to [Kind], such as programs, disk images and databases.
 */
enum class FileClass {
    FOLDER, IMAGE, VIDEO, MUSIC, DOCUMENT, SPREADSHEET, PRESENTATION, CODE, ARCHIVE, DISK, PACKAGE, PROGRAM, FONT, DATABASE, OTHER;

    companion object {
        /** The ones [Kind] doesn't know or puts somewhere else. */
        private val byExt: Map<String, FileClass> = buildMap {
            fun put(c: FileClass, exts: String) = exts.split(' ').forEach { put(it, c) }
            put(IMAGE, "jpe jfif svgz jxl psd xcf cr2 cr3 nef arw orf rw2 raf pef srw tga dib cur jxr wdp hdp dds qoi ppm pgm pbm pnm")
            put(VIDEO, "ogv")
            put(MUSIC, "oga")
            put(DOCUMENT, "markdown rst docm dot dotx dotm ott fodt odm otm oth odg otg fodg odf")
            put(SPREADSHEET, "csv tsv ots fods")
            put(PRESENTATION, "otp fodp")
            put(CODE, "yaml yml toml tex mjs cjs mts cts tsx jsx cs rb php pl lua swift dart vue cmake scss sass less zig hs scala")
            put(ARCHIVE, "cbz cbr cb7 cbt lz4 cab jar")
            put(DISK, "iso img vhd vhdx vmdk dmg")
            put(PACKAGE, "msi msix appx deb rpm appimage")
            put(PROGRAM, "sh bash zsh fish ps1 bat cmd exe dll com sys lnk desktop")
            put(DATABASE, "odb sqlite db mdb accdb")
        }
        private val byName = mapOf(
            "makefile" to CODE, "gnumakefile" to CODE, "dockerfile" to CODE,
            "readme" to DOCUMENT, "license" to DOCUMENT, "copying" to DOCUMENT, "authors" to DOCUMENT, "changelog" to DOCUMENT,
        )

        /** Of the documents and the programs, the ones that are plain text. */
        private val plain = "txt md markdown log rst ini cfg conf nfo lrc srt csv tsv sh bash zsh fish ps1 bat cmd desktop".split(' ').toSet()

        fun of(e: FileEntry): FileClass {
            if (e.isDir) return FOLDER
            // a video that small doesn't exist (it goes in pieces of 188 bytes): it's TypeScript
            if (e.ext == "ts") return if (e.size > 8 shl 20 || e.size > 256 shl 10 && e.size % 188 == 0L) VIDEO else CODE
            if ('.' !in e.name.drop(1)) return byName[e.name.lowercase().removePrefix(".")] ?: OTHER
            return byExt[e.ext] ?: when (e.kind) {
                Kind.FOLDER -> FOLDER
                Kind.IMAGE -> IMAGE
                Kind.VIDEO -> VIDEO
                Kind.AUDIO -> MUSIC
                Kind.PDF, Kind.TEXT, Kind.DOCUMENT, Kind.EBOOK -> DOCUMENT
                Kind.CODE -> CODE
                Kind.SHEET -> SPREADSHEET
                Kind.SLIDES -> PRESENTATION
                Kind.ARCHIVE -> ARCHIVE
                Kind.APK -> PACKAGE
                Kind.FONT -> FONT
                Kind.OTHER -> OTHER
            }
        }

        /** Whether its first lines could be read: it's a text, or nothing says what it is and they'll tell. */
        fun mayBeText(e: FileEntry): Boolean = !e.isDir && e.size > 0 && when (of(e)) {
            CODE, OTHER -> true
            DOCUMENT -> e.ext in plain || '.' !in e.name.drop(1)
            SPREADSHEET, PROGRAM -> e.ext in plain
            else -> false
        }
    }
}

/** What the label of a card says of a file: its extension, in capitals and cut to four letters; null if it hasn't got one that looks like it. */
fun extLabel(name: String): String? {
    val dot = name.lastIndexOf('.')
    if (dot <= 0 || dot == name.lastIndex) return null
    val ext = name.substring(dot + 1)
    if (ext.length > 10 || !ext.all { it.isLetterOrDigit() || it in "+-_" }) return null
    return ext.uppercase().take(4)
}
