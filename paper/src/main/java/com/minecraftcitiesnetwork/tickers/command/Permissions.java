package com.minecraftcitiesnetwork.tickers.command;

/** Every permission node. Each is declared in paper-plugin.yml with a description and a default. */
public final class Permissions {

    /** Marks a player as staff: they receive staff alerts and may be given tickets. */
    public static final String STAFF = "tickers.staff";

    public static final String OPEN = "tickers.command.open";
    public static final String REPORT = "tickers.command.report";
    public static final String CANCEL = "tickers.command.cancel";
    public static final String STATUS = "tickers.command.status";
    public static final String STATS = "tickers.command.stats";
    public static final String HELP = "tickers.command.help";
    public static final String ABOUT = "tickers.command.about";

    public static final String LIST = "tickers.command.list";
    public static final String NEXT = "tickers.command.next";
    public static final String SELECT = "tickers.command.select";
    public static final String INFO = "tickers.command.info";
    public static final String TP = "tickers.command.tp";
    public static final String FLY = "tickers.command.fly";
    public static final String DROP = "tickers.command.drop";
    public static final String CLOSE = "tickers.command.close";
    public static final String REJECT = "tickers.command.reject";
    public static final String RELOAD = "tickers.command.reload";

    /** Seeing another staff member's stats with /ticket stats <name>. */
    public static final String STATS_OTHERS = "tickers.command.stats.others";
    public static final String TOP = "tickers.command.top";
    public static final String HISTORY = "tickers.command.history";
    public static final String RESET = "tickers.command.reset";
    public static final String SHOP = "tickers.command.shop";
    public static final String POINTS = "tickers.command.points";
    public static final String POINTS_OTHERS = "tickers.command.points.others";
    public static final String POINTS_LOG = "tickers.command.points.log";
    public static final String POINTS_ADJUST = "tickers.command.points.adjust";

    /** Reading any ticket's saved chat. */
    public static final String TRANSCRIPT = "tickers.command.transcript";
    public static final String TRANSFER = "tickers.command.transfer";
    /** Joining a mentee's ticket as a helper, and leaving it. */
    public static final String JOIN = "tickers.command.join";
    /** Joining any ticket as a helper, without being a mentor of its lead. */
    public static final String JOIN_ANY = "tickers.command.join.any";
    public static final String ESCALATE = "tickers.command.escalate";
    /** Setting up who mentors whom. */
    public static final String MENTOR_MANAGE = "tickers.command.mentor.manage";
    /** Going back to where you were before a ticket moved you. */
    public static final String RETURN = "tickers.command.return";
    /** Removing every ticket a player has. */
    public static final String REMOVE = "tickers.command.remove";
    /** Suspending and resuming your own waiting ticket. */
    public static final String SUSPEND = "tickers.command.suspend";
    /** Going off duty and coming back. */
    public static final String DUTY = "tickers.command.duty";
    public static final String DUTY_LIST = "tickers.command.duty.list";
    /** Taking another staff member off duty. */
    public static final String DUTY_OTHERS = "tickers.command.duty.others";

    /** Every player action. */
    public static final String PLAYER_ALL = "tickers.player.*";
    /** Every staff action, and being staff. */
    public static final String STAFF_ALL = "tickers.staff.*";

    private Permissions() {
    }
}
