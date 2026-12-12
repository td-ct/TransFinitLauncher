# AGENTS.md – Versionsregeln für AI-Agenten

> **Versionsregeln (strikt einhalten):**
> 1. Versionsnummern haben die Form `vMAJOR.MINOR.PATCH`, z. B. `v0.1.0`.
> 2. Neue Projekte starten bei **v0.1.0**.
> 3. Alles mit MAJOR = 0 (**v0.x.x**) gilt als Pre-Release (Alpha/Beta-Phase), nicht als stabil. Die Phase wird nur textuell (Changelog/Kommentar) festgehalten, nicht als Versionssuffix.
> 4. **MAJOR- und MINOR-Nummern werden ausschließlich vom Menschen (Projektinhaber) vergeben.** Erhöhe diese niemals selbst, auch nicht bei großen Änderungen, Refactorings oder Breaking Changes. Sprünge wie v0.3.132 auf v0.4.0 macht nur der Mensch.
> 5. Du darfst ausschließlich die **letzte Stelle (PATCH)** erhöhen. Diese Zahl darf beliebig groß und nicht aufeinanderfolgend sein (v0.2.91894123 ist gültig).
> 6. Wenn unklar ist, welche Version als nächstes gilt, hast du eine Versionsnummer vergessen, oder der menschliche Wechsel (z. B. v0.3.x auf v0.4.0) noch nicht stattgefunden hat: **Frag nach, rate nie.**
> 7. Ab v1.0.0 gilt klassisches SemVer: Breaking Change = Major, abwärtskompatible Erweiterung = Minor, Fixes = Patch. Major und Minor auch dann nur per menschlichem Kommando.
> 8. Develop auf dem Entwicklungszweig; auf den Branch **production** wird nur auf explizites Kommando des Menschen gemerged/tagged (release on command). Frage im Zweifel nach, statt selbst zu releasen.
