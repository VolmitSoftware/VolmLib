package art.arcane.volmlib.nativelib.terrain;

/** What the server's canSurvive rule says about a plant on a ground block. */
public enum SurvivalAnswer {
    SURVIVES,
    FAILS,
    /** The rule could not be asked, so the caller's own placement table has to decide. */
    UNANSWERED
}
