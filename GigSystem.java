import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Savepoint;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

import java.time.LocalDateTime;
import java.sql.Timestamp;

public class GigSystem {

    public static void main(String[] args) {

        // You should only need to fetch the connection details once
        // You might need to change this to either getSocketConnection() or getPortConnection() - see below
        Connection conn = getSocketConnection();

        boolean repeatMenu = true;

        while(repeatMenu){
            System.out.println("_________________________");
            System.out.println("________GigSystem________");
            System.out.println("_________________________");

            
            System.out.println("q: Quit");

            String menuChoice = readEntry("Please choose an option: ");

            if(menuChoice.length() == 0){
                //Nothing was typed (user just pressed enter) so start the loop again
                continue;
            }
            char option = menuChoice.charAt(0);

            /**
             * If you are going to implement a menu, you must read input before you call the actual methods
             * Do not read input from any of the actual task methods
             */
            switch(option){
                case '1':
                    break;

                case '2':
                    break;
                case '3':
                    break;
                case '4':
                    break;
                case '5':
                    break;
                case '6':
                    break;
                case '7':
                    break;
                case '8':
                    break;
                case 'q':
                    repeatMenu = false;
                    break;
                default: 
                    System.out.println("Invalid option");
            }
        }
        try{
            conn.close();
        }catch(Exception e){
            e.printStackTrace();
        }

    }

    /*
     * You should not change the names, input parameters or return types of any of the predefined methods in GigSystem.java
     * You may add extra methods if you wish (and you may overload the existing methods - as long as the original version is implemented)
     */

    public static String[][] task1(Connection conn, int gigID){
        // One row per performance, in order of appearance.
        // to_char gives 24-hour HH:MI with no seconds; the off time is
        // the on time plus the duration in minutes.
        String sql =
            "SELECT a.actname, " +
            "       to_char(ag.ontime, 'HH24:MI'), " +
            "       to_char(ag.ontime + ag.duration * INTERVAL '1 minute', 'HH24:MI') " +
            "FROM act_gig ag " +
            "JOIN act a ON a.actid = ag.actid " +
            "WHERE ag.gigid = ? " +
            "ORDER BY ag.ontime";

        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, gigID);
            try (ResultSet rs = ps.executeQuery()) {
                return convertResultToStrings(rs);
            }
        } catch (SQLException e) {
            e.printStackTrace();
            return null;
        }
    }

    public static void task2(Connection conn, String venue, String gigTitle, LocalDateTime gigStart,
                         int adultTicketPrice, ActPerformanceDetails[] actDetails) {
        try {
            conn.setAutoCommit(false);

            // Convert the performance times to a SQL array so the earliest can be found with MIN in SQL
            Timestamp[] times = new Timestamp[actDetails.length];
            for (int i = 0; i < actDetails.length; i++) {
                times[i] = Timestamp.valueOf(actDetails[i].getOnTime());
            }

            // The gig start is the earliest performance. The venue is looked up by name,
            // so an unknown venue inserts no row and triggers the exception below.
            int gigId;
            String gigSql = "INSERT INTO gig (venueid, gigtitle, gigdatetime, gigstatus) " +
                            "SELECT venueid, ?, (SELECT MIN(t) FROM unnest(?::timestamp[]) AS t), 'G' " +
                            "FROM venue WHERE venuename = ? RETURNING gigid";
            try (PreparedStatement ps = conn.prepareStatement(gigSql)) {
                ps.setString(1, gigTitle);
                ps.setArray(2, conn.createArrayOf("timestamp", times));
                ps.setString(3, venue);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) throw new SQLException("Unknown venue: " + venue);
                    gigId = rs.getInt(1);
                }
            }

            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO gig_ticket (gigid, pricetype, price) VALUES (?, 'A', ?)")) {
                ps.setInt(1, gigId);
                ps.setInt(2, adultTicketPrice);
                ps.executeUpdate();
            }

            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO act_gig (actid, gigid, actgigfee, ontime, duration) VALUES (?,?,?,?,?)")) {
                for (ActPerformanceDetails d : actDetails) {
                    ps.setInt(1, d.getActID());
                    ps.setInt(2, gigId);
                    ps.setInt(3, d.getFee());
                    ps.setTimestamp(4, Timestamp.valueOf(d.getOnTime()));
                    ps.setInt(5, d.getDuration());
                    ps.addBatch();
                }
                ps.executeBatch();
            }

            // The deferred business-rule triggers fire here; a violation throws
            conn.commit();
        } catch (Exception e) {
            e.printStackTrace();
            try { conn.rollback(); } catch (SQLException e2) { e2.printStackTrace(); }
        } finally {
            try { conn.setAutoCommit(true); } catch (SQLException e) { e.printStackTrace(); }
        }
    }

    /* 
    public static void task2(Connection conn, String venue, String gigTitle, LocalDateTime gigStart,
                         int adultTicketPrice, ActPerformanceDetails[] actDetails) {
        try {
            conn.setAutoCommit(false);

            // Look the venue up by name inside the INSERT; an unknown venue inserts no row
            int gigId;
            String gigSql = "INSERT INTO gig (venueid, gigtitle, gigdatetime, gigstatus) " +
                            "SELECT venueid, ?, ?, 'G' FROM venue WHERE venuename = ? RETURNING gigid";
            try (PreparedStatement ps = conn.prepareStatement(gigSql)) {
                ps.setString(1, gigTitle);
                ps.setTimestamp(2, Timestamp.valueOf(start));
                ps.setString(3, venue);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) throw new SQLException("Unknown venue: " + venue);
                    gigId = rs.getInt(1);
                }
            }

            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO gig_ticket (gigid, pricetype, price) VALUES (?, 'A', ?)")) {
                ps.setInt(1, gigId);
                ps.setInt(2, adultTicketPrice);
                ps.executeUpdate();
            }

            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO act_gig (actid, gigid, actgigfee, ontime, duration) VALUES (?,?,?,?,?)")) {
                for (ActPerformanceDetails d : actDetails) {
                    ps.setInt(1, d.getActID());
                    ps.setInt(2, gigId);
                    ps.setInt(3, d.getFee());
                    ps.setTimestamp(4, Timestamp.valueOf(d.getOnTime()));
                    ps.setInt(5, d.getDuration());
                    ps.addBatch();
                }
                ps.executeBatch();
            }

            // The deferred business-rule triggers fire here; a violation throws
            conn.commit();
        } catch (Exception e) {
            e.printStackTrace();
            try { conn.rollback(); } catch (SQLException e2) { e2.printStackTrace(); }
        } finally {
            try { conn.setAutoCommit(true); } catch (SQLException e) { e.printStackTrace(); }
        }
    } */

    public static void task3(Connection conn, int gigid, String name, String email, String ticketType) {
        // INSERT ... SELECT only produces a row if the gig is going ahead and offers
        // that price type, and copies the price so the cost always matches gig_ticket.
        // The capacity rule (BR-8) is enforced by the ticket trigger.
        String sql = "INSERT INTO ticket (gigid, pricetype, cost, customername, customeremail) " +
                    "SELECT gt.gigid, gt.pricetype, gt.price, ?, ? " +
                    "FROM gig_ticket gt JOIN gig g ON g.gigid = gt.gigid " +
                    "WHERE gt.gigid = ? AND gt.pricetype = ? AND g.gigstatus = 'G'";
        try {
            conn.setAutoCommit(false);
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, name);
                ps.setString(2, email);
                ps.setInt(3, gigid);
                ps.setString(4, ticketType);
                ps.executeUpdate();   // 0 rows = inconsistent request, nothing changes
            }
            conn.commit();
        } catch (Exception e) {
            e.printStackTrace();
            try { conn.rollback(); } catch (SQLException e2) { e2.printStackTrace(); }
        } finally {
            try { conn.setAutoCommit(true); } catch (SQLException e) { e.printStackTrace(); }
        }
    }

    public static String[][] task4(Connection conn, int gigID, String actName) {
        try {
            conn.setAutoCommit(false);

            // Lock the gig and read its status
            String status;
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT gigstatus FROM gig WHERE gigid = ? FOR UPDATE")) {
                ps.setInt(1, gigID);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) { conn.rollback(); return null; }   // no such gig
                    status = rs.getString(1);
                }
            }

            boolean cancelWholeGig = status.equals("C");

            // Is this act the headliner (performs last)? Then the whole gig is cancelled.
            if (!cancelWholeGig) {
                String headSql =
                    "SELECT EXISTS (SELECT 1 FROM act_gig ag JOIN act a ON a.actid = ag.actid " +
                    "  WHERE ag.gigid = ? AND a.actname = ? " +
                    "  AND ag.ontime + ag.duration * INTERVAL '1 minute' = " +
                    "      (SELECT MAX(ontime + duration * INTERVAL '1 minute') FROM act_gig WHERE gigid = ?))";
                try (PreparedStatement ps = conn.prepareStatement(headSql)) {
                    ps.setInt(1, gigID);
                    ps.setString(2, actName);
                    ps.setInt(3, gigID);
                    try (ResultSet rs = ps.executeQuery()) {
                        rs.next();
                        cancelWholeGig = rs.getBoolean(1);
                    }
                }
            }

            if (!cancelWholeGig) {
                // Try the single-act cancellation inside a savepoint so it can be undone
                Savepoint sp = conn.setSavepoint();
                try {
                    // Each later performance moves earlier by the total length of this
                    // act's performances that came before it. Intervals are untouched, so
                    // neighbouring intervals merge naturally.
                    String shiftSql =
                        "UPDATE act_gig ag SET ontime = ag.ontime - (" +
                        "  SELECT COALESCE(SUM(c.duration), 0) * INTERVAL '1 minute' " +
                        "  FROM act_gig c JOIN act a ON a.actid = c.actid " +
                        "  WHERE c.gigid = ag.gigid AND a.actname = ? AND c.ontime < ag.ontime) " +
                        "WHERE ag.gigid = ? " +
                        "  AND ag.actid <> (SELECT actid FROM act WHERE actname = ?)";
                    try (PreparedStatement ps = conn.prepareStatement(shiftSql)) {
                        ps.setString(1, actName);
                        ps.setInt(2, gigID);
                        ps.setString(3, actName);
                        ps.executeUpdate();
                    }
                    try (PreparedStatement ps = conn.prepareStatement(
                            "DELETE FROM act_gig WHERE gigid = ? " +
                            "AND actid = (SELECT actid FROM act WHERE actname = ?)")) {
                        ps.setInt(1, gigID);
                        ps.setString(2, actName);
                        ps.executeUpdate();
                    }
                    // Fire the deferred rule checks now so a violation is caught here
                    try (java.sql.Statement st = conn.createStatement()) {
                        st.execute("SET CONSTRAINTS ALL IMMEDIATE");
                    }
                    conn.commit();
                    conn.setAutoCommit(true);
                    return task1(conn, gigID);   // updated line-up
                } catch (SQLException e) {
                    conn.rollback(sp);           // rules broken: undo the shift...
                    cancelWholeGig = true;       // ...and cancel the whole gig instead
                }
            }

            // Cancel the entire gig: keep act_gig, zero ticket costs (price untouched)
            try (PreparedStatement ps = conn.prepareStatement(
                    "UPDATE gig SET gigstatus = 'C' WHERE gigid = ?")) {
                ps.setInt(1, gigID);
                ps.executeUpdate();
            }
            try (PreparedStatement ps = conn.prepareStatement(
                    "UPDATE ticket SET cost = 0 WHERE gigid = ?")) {
                ps.setInt(1, gigID);
                ps.executeUpdate();
            }
            String[][] result;
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT DISTINCT customername, customeremail FROM ticket " +
                    "WHERE gigid = ? ORDER BY customername, customeremail")) {
                ps.setInt(1, gigID);
                try (ResultSet rs = ps.executeQuery()) {
                    result = convertResultToStrings(rs);
                }
            }
            conn.commit();
            return result;
        } catch (Exception e) {
            e.printStackTrace();
            try { conn.rollback(); } catch (SQLException e2) { e2.printStackTrace(); }
            return null;
        } finally {
            try { conn.setAutoCommit(true); } catch (SQLException e) { e.printStackTrace(); }
        }
    }

    public static String[][] task5(Connection conn) {
        // cost = venue hire + one fee per act (DISTINCT handles BR-4);
        // revenue = what's already sold; tickets = ceil(shortfall / cheapest non-zero price)
        String sql = """
            SELECT g.gigid,
                GREATEST(0, CEIL((v.hirecost + COALESCE(f.fees, 0) - COALESCE(t.revenue, 0))::numeric
                                    / p.minprice))::int
            FROM gig g
            JOIN venue v ON v.venueid = g.venueid
            JOIN (SELECT gigid, MIN(price) AS minprice FROM gig_ticket
                WHERE price > 0 GROUP BY gigid) p ON p.gigid = g.gigid
            LEFT JOIN (SELECT gigid, SUM(actgigfee) AS fees
                    FROM (SELECT DISTINCT gigid, actid, actgigfee FROM act_gig) d
                    GROUP BY gigid) f ON f.gigid = g.gigid
            LEFT JOIN (SELECT gigid, SUM(cost) AS revenue FROM ticket GROUP BY gigid) t
                ON t.gigid = g.gigid
            WHERE g.gigstatus <> 'C'
            ORDER BY g.gigid
            """;
        return runQuery(conn, sql);
    }

    public static String[][] task6(Connection conn) {
        // headliner = act whose performance ends last in each gig
        String sql = """
            WITH headliner AS (
                SELECT DISTINCT ON (gigid) gigid, actid
                FROM act_gig
                ORDER BY gigid, ontime + duration * INTERVAL '1 minute' DESC),
            sold AS (
                SELECT a.actname, EXTRACT(YEAR FROM g.gigdatetime)::int AS yr, COUNT(*) AS n
                FROM headliner h
                JOIN gig g ON g.gigid = h.gigid
                JOIN act a ON a.actid = h.actid
                JOIN ticket t ON t.gigid = g.gigid
                WHERE g.gigstatus <> 'C'
                GROUP BY a.actname, yr),
            rolled AS (
                SELECT actname, yr::text AS yr, n FROM sold
                UNION ALL
                SELECT actname, 'Total', SUM(n) FROM sold GROUP BY actname),
            ranked AS (
                SELECT *, SUM(CASE WHEN yr = 'Total' THEN n END) OVER (PARTITION BY actname) AS total
                FROM rolled)
            SELECT actname, yr, n FROM ranked
            ORDER BY total, actname, (yr = 'Total'), yr
            """;
        return runQuery(conn, sql);
    }

    public static String[][] task7(Connection conn) {
        // A customer is "regular" for an act if they attended a headlined gig in
        // every year the act headlined. Ordered by tickets bought for those gigs.
        String sql = """
            WITH headliner AS (
                SELECT DISTINCT ON (gigid) gigid, actid
                FROM act_gig
                ORDER BY gigid, ontime + duration * INTERVAL '1 minute' DESC),
            hg AS (
                SELECT h.actid, g.gigid, EXTRACT(YEAR FROM g.gigdatetime) AS yr
                FROM headliner h JOIN gig g ON g.gigid = h.gigid
                WHERE g.gigstatus <> 'C'),
            act_years AS (
                SELECT actid, COUNT(DISTINCT yr) AS n_years FROM hg GROUP BY actid),
            cust AS (
                SELECT hg.actid, t.customeremail, MIN(t.customername) AS customername,
                    COUNT(*) AS tickets, COUNT(DISTINCT hg.yr) AS years_attended
                FROM hg JOIN ticket t ON t.gigid = hg.gigid
                GROUP BY hg.actid, t.customeremail)
            SELECT a.actname, COALESCE(c.customername, '[None]')
            FROM act_years ay
            JOIN act a ON a.actid = ay.actid
            LEFT JOIN cust c ON c.actid = ay.actid AND c.years_attended = ay.n_years
            ORDER BY a.actname, c.tickets DESC NULLS LAST, c.customername
            """;
        return runQuery(conn, sql);
    }

    public static String[][] task8(Connection conn) {
        // price = rounded average ticket cost over non-cancelled gigs;
        // tickets = ceil((hire + standardfee) / price), kept only if it fits the venue
        String sql = """
            WITH avg_price AS (
                SELECT ROUND(AVG(t.cost)) AS price
                FROM ticket t JOIN gig g ON g.gigid = t.gigid
                WHERE g.gigstatus <> 'C'),
            pairs AS (
                SELECT v.venuename, a.actname, v.capacity,
                    CEIL((v.hirecost + a.standardfee)::numeric / ap.price)::int AS needed
                FROM venue v CROSS JOIN act a CROSS JOIN avg_price ap)
            SELECT venuename, actname, needed
            FROM pairs
            WHERE needed <= capacity
            ORDER BY venuename, needed DESC, actname
            """;
        return runQuery(conn, sql);
    }

    // Shared helper for the parameter-free SELECT tasks
    private static String[][] runQuery(Connection conn, String sql) {
        try (PreparedStatement ps = conn.prepareStatement(sql);
            ResultSet rs = ps.executeQuery()) {
            return convertResultToStrings(rs);
        } catch (SQLException e) {
            e.printStackTrace();
            return null;
        }
    }


    // extra jic 
    /*
    public static void task2(Connection conn, String venue, String gigTitle, LocalDateTime gigStart, int adultTicketPrice, ActPerformanceDetails[] actDetails){
        
    }

    public static void task3(Connection conn, int gigid, String name, String email, String ticketType){
        
    }

    public static String[][] task4(Connection conn, int gigID, String actName){
        return null;
    }

    public static String[][] task5(Connection conn){
        return null;
    }

    public static String[][] task6(Connection conn){
        return null;
    }

    public static String[][] task7(Connection conn){
        return null;
    }

    public static String[][] task8(Connection conn){
        return null;
    }

    */

    /**
     * Prompts the user for input
     * @param prompt Prompt for user input
     * @return the text the user typed
     */
    private static String readEntry(String prompt) {
        
        try {
            StringBuffer buffer = new StringBuffer();
            System.out.print(prompt);
            System.out.flush();
            int c = System.in.read();
            while(c != '\n' && c != -1) {
                buffer.append((char)c);
                c = System.in.read();
            }
            return buffer.toString().trim();
        } catch (IOException e) {
            return "";
        }

    }
     
    /**
    * Gets the connection to the database using the Postgres driver, connecting via unix sockets
    * @return A JDBC Connection object
    */
    public static Connection getSocketConnection() {
        Properties props = new Properties();
        props.setProperty("socketFactory", "org.newsclub.net.unix.AFUNIXSocketFactory$FactoryArg");
        props.setProperty("socketFactoryArg", System.getenv("HOME") + "/cs258-postgres/postgres/tmp/.s.PGSQL.5432");
        Connection conn;
        try {
            conn = DriverManager.getConnection("jdbc:postgresql://localhost/cwk", props);
            return conn;
        } catch (Exception e) {
            e.printStackTrace();
        }
        return null;
    }

    /**
     * Gets the connection to the database using the Postgres driver, connecting via TCP/IP port
     * @return A JDBC Connection object
     */
    public static Connection getPortConnection() {
        
        String user = "postgres";
        String passwrd = "password";
        Connection conn;

        try {
            Class.forName("org.postgresql.Driver");
        } catch (ClassNotFoundException x) {
            System.out.println("Driver could not be loaded");
        }

        try {
            conn = DriverManager.getConnection("jdbc:postgresql://127.0.0.1:5432/cwk?user="+ user +"&password=" + passwrd);
            return conn;
        } catch(SQLException e) {
            System.err.format("SQL State: %s\n%s\n", e.getSQLState(), e.getMessage());
            e.printStackTrace();
            System.out.println("Error retrieving connection");
            return null;
        }
    }

    /**
     * Iterates through a ResultSet and converts to a 2D Array of Strings
     * @param rs JDBC ResultSet
     * @return 2D Array of Strings
     */
     public static String[][] convertResultToStrings(ResultSet rs) {
        List<String[]> output = new ArrayList<>();
        String[][] out = null;
        try {
            int columns = rs.getMetaData().getColumnCount();
            while (rs.next()) {
                String[] thisRow = new String[columns];
                for (int i = 0; i < columns; i++) {
                    thisRow[i] = rs.getString(i + 1);
                }
                output.add(thisRow);
            }
            out = new String[output.size()][columns];
            for (int i = 0; i < output.size(); i++) {
                out[i] = output.get(i);
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        return out;
    }

    public static void printTable(String[][] out){
        int numCols = out[0].length;
        int w = 20;
        int widths[] = new int[numCols];
        for(int i = 0; i < numCols; i++){
            widths[i] = w;
        }
        printTable(out,widths);
    }

    public static void printTable(String[][] out, int[] widths){
        for(int i = 0; i < out.length; i++){
            for(int j = 0; j < out[i].length; j++){
                System.out.format("%"+widths[j]+"s",out[i][j]);
                if(j < out[i].length - 1){
                    System.out.print(",");
                }
            }
            System.out.println();
        }
    }

}
