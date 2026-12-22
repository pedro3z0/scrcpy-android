package app.p3dr0.scrcpyclient.util

/**
 * Quotes a value for a POSIX shell: wraps it in single quotes and escapes
 * embedded single quotes. Safe for paths and other arbitrary strings.
 */
fun shellQuote(value: String): String = "'" + value.replace("'", "'\\''") + "'"
