package com.zirakusa.grabadora.mcp

/** What the caller may do: READ lists the recordings and their flags; WRITE may also rename, hear (with the switch) and ask for text. */
enum class Access(val key: String) { READ("read"), WRITE("write") }
