package com.zirakusa.grabadora.data

/** What may leave the app in text: the only door for the names and transcripts that go to Arka or Inicio ([Secrets]). */
object Veil {
    /** Grabadora's own «20261121_063640» is a date, not a code; every other name goes through the detector. */
    fun name(name: String) = if (Names.stamped(name)) name else Secrets.mask(name)
    fun file(r: Recording) = name(r.name) + r.extension
    /** A recording called «Claves del banco» makes what is said in it suspicious too. */
    fun transcript(r: Recording, text: String) = Secrets.mask(text, Secrets.level(r.name))
}
