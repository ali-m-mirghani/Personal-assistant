package com.personal.assistant.data

import java.io.File
import java.io.IOException

/**
 * Every version of a conversation (ideas 43, 98): each message has a parent, and each parent remembers which of
 * its replies is shown. The .chat file stays what it was: the shown path only, so older chats need no migration.
 * The tree appears beside it (.tree) the first time a message is edited or answered again.
 *
 * No version is dropped (idea 168). Earlier releases bounded the .chat file, so its oldest messages may be in the
 * tree only: [sync] matches by overlap.
 */
class ChatTree(private val file: File) {
    private class Node(val entry: ChatLog.Entry?) {
        val kids = ArrayList<Node>()
        /** Index into [kids]; -1 while a new version is awaited. */
        var active = -1
        fun next() = kids.getOrNull(active)
        fun add(e: ChatLog.Entry): Node = Node(e).also { kids.add(it); active = kids.lastIndex }
    }

    private val root = Node(null)

    init {
        read()
    }

    private fun path(): List<Node> = generateSequence(root.next()) { it.next() }.toList()

    fun entries(): List<ChatLog.Entry> = path().map { it.entry!! }

    /** Takes in what was written to the .chat file since the last change. */
    fun sync(shown: List<ChatLog.Entry>) {
        val path = entries()
        var from = 0
        while (from < path.size) {
            val common = path.size - from
            if (common <= shown.size && path.subList(from, path.size) == shown.subList(0, common)) break
            from++
        }
        var leaf = path().lastOrNull() ?: root
        for (e in shown.drop(path.size - from)) leaf = leaf.add(e)
    }

    /** Where entry [index] of the shown file sits in the whole path. */
    private fun position(shown: List<ChatLog.Entry>, index: Int) = path().size - shown.size + index

    private fun parent(position: Int): Node? = if (position == 0) root else path().getOrNull(position - 1)

    /** Ends the path before [index], so what comes next is a new version beside the old one. */
    fun cut(shown: List<ChatLog.Entry>, index: Int): Boolean {
        sync(shown)
        val at = position(shown, index)
        if (index !in shown.indices || at < 0) return false
        parent(at)?.active = -1
        return true
    }

    /** (current, total) for each shown entry, current counted from 1. */
    fun versions(shown: List<ChatLog.Entry>): List<Pair<Int, Int>> {
        sync(shown)
        val path = path()
        val first = path.size - shown.size
        return shown.indices.map { i ->
            val at = first + i
            val p = if (at == 0) root else path.getOrNull(at - 1)
            if (p == null) 1 to 1 else (p.active + 1) to p.kids.size
        }
    }

    /** Shows the version [step] away from the one at [index], with everything that followed it. */
    fun switch(shown: List<ChatLog.Entry>, index: Int, step: Int): Boolean {
        sync(shown)
        if (index !in shown.indices) return false
        val p = parent(position(shown, index)) ?: return false
        val next = p.active + step
        if (next !in p.kids.indices) return false
        p.active = next
        return true
    }

    /** One line per message: parent's number (0 is the start), shown reply, then the message as in a .chat file. */
    fun save(): Boolean {
        val lines = ArrayList<String>()
        lines.add("0\t${root.active}")
        val queue = ArrayDeque<Pair<Node, Int>>()
        root.kids.forEach { queue.add(it to 0) }
        while (queue.isNotEmpty()) {
            val (node, parent) = queue.removeFirst()
            val id = lines.size
            lines.add("$parent\t${node.active}\t${ChatLog.encode(node.entry!!)}")
            node.kids.forEach { queue.add(it to id) }
        }
        return try {
            SafeFile.write(file, lines.joinToString("") { it + "\n" })
            true
        } catch (e: IOException) {
            false
        }
    }

    private fun read() {
        val lines = try {
            if (file.isFile) file.readLines(Charsets.UTF_8) else return
        } catch (e: IOException) {
            return
        }
        val nodes = arrayListOf(root)
        val actives = arrayListOf(lines.firstOrNull()?.substringAfter('\t')?.toIntOrNull() ?: -1)
        for (line in lines.drop(1)) {
            val parts = line.split('\t', limit = 3)
            val parent = parts[0].toIntOrNull()?.let { nodes.getOrNull(it) }
            val entry = parts.getOrNull(2)?.let(ChatLog::decode)
            // A damaged line ends the reading: what follows may hang from it.
            if (parent == null || entry == null) break
            val node = Node(entry)
            parent.kids.add(node)
            nodes.add(node)
            actives.add(parts[1].toIntOrNull() ?: -1)
        }
        nodes.forEachIndexed { i, n -> n.active = actives[i].coerceIn(-1, n.kids.lastIndex) }
    }
}
