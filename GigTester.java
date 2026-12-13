import java.util.Date;
import java.net.ConnectException;
import java.sql.Connection;
import java.sql.SQLException;
import java.text.SimpleDateFormat;

import java.util.Random;
import java.util.GregorianCalendar;

import java.time.LocalDateTime;

public class GigTester {
    public static void main(String[] args) throws SQLException{
        if(args.length > 0){
            if(args[0].equals("reset")){
                //Using the same seednum will generate consistent 'random' data. 
                //Run the script with a different test number to change the data
                //Or leave as -1 to get 'random' data
                int rSeed = -1;
                if(args.length > 1){
                    try {
                        rSeed = Integer.parseInt(args[1]);
                    } catch (Exception e) {
                        System.err.println("Setting data to random seed");
                        rSeed = -1;
                    }
                }
                generateTestDataMain(rSeed);
            }
            if(args[0].equals("test")){
                String warning = "WARNING: These tests have NOT been fully implemented, it is up to you to read them and check the logic\n"
                + "WARNING: Please note that tests 1-6 are based on testbig.sql, tests 7 and 8 are based on testsmall.sql";
                System.out.println(warning);
                System.err.println(warning);
                if(args.length > 1){
                    int test = Integer.parseInt(args[1]);
                    switch(test){
                        case 1:
                            System.out.println("Test 1 status: " + testTask1());
                            break;
                        case 2:
                            System.out.println("Test 2 status: " + testTask2());
                            break;
                        case 3:
                            System.out.println("Test 3 status: " + testTask3());
                            break;
                        case 4:
                            System.out.println("Test 4 status: " + testTask4());
                            break;
                        case 5:
                            System.out.println("Test 5 status: " + testTask5());
                            break;
                        case 6:
                            System.out.println("Test 6 status: " + testTask6());
                            break;
                        case 7:
                            System.out.println("Test 7 status: " + testTask7());
                            break;
                        case 8:
                            System.out.println("Test 8 status: " + testTask8());
                            break;
                    }
                }
            }
        }
    }

    public static boolean testTask1(){
        Connection conn = GigSystem.getSocketConnection();
        String[][] out = GigSystem.task1(conn,11);
        String[] gigacts = {"ViewBee 40", "The Where", "The Selecter"};
        String[] ontime = {"18:00", "19:00", "20:25"};
        String[] offtime = {"18:45","20:10", "21:25"};
        try {
            if(out.length != gigacts.length){
                throw new TestFailedException("Length " + out.length,"Length " + gigacts.length);
            }
            if(out[0].length != 3){
                throw new TestFailedException("Columns " + out[0].length, "3");
            }
            for(int i = 0; i < out.length; i++){
                checkValues(out[i][0],gigacts[i]);
                checkValues(out[i][1],ontime[i]);
                checkValues(out[i][2],offtime[i]);
            }
            conn.close();            
        } catch (Exception e) {
            e.printStackTrace();
            try{
                conn.close();
            }catch(Exception e2){
                e2.printStackTrace();
            }
            return false;
        }

        return true;
    }
    
    public static boolean testTask2(){
        LocalDateTime[] onDates = {
            LocalDateTime.of(2021, java.time.Month.NOVEMBER, 2, 20, 0),
            LocalDateTime.of(2021, java.time.Month.NOVEMBER, 2, 20, 30),
            LocalDateTime.of(2021, java.time.Month.NOVEMBER, 2, 21, 30)};
        ActPerformanceDetails[] apd = {
            new ActPerformanceDetails(3, 20000, onDates[0], 30),
            new ActPerformanceDetails(4, 30000, onDates[1], 40),
            new ActPerformanceDetails(6, 10000, onDates[2], 20)};

        Connection conn = GigSystem.getSocketConnection();
        try {
            GigSystem.task2(conn, venues[3], "The November Party", onDates[0], 40, apd);

            int gigid = queryInt(conn, "SELECT COALESCE(MAX(gigid),-1) FROM gig WHERE gigtitle='The November Party'");
            if (gigid <= 10000) throw new TestFailedException("gigid " + gigid, "> 10000");

            checkInt(queryInt(conn, "SELECT count(*) FROM gig WHERE gigid=" + gigid
                    + " AND gigdatetime='2021-11-02 20:00' AND gigstatus='G'"), 1);
            checkInt(queryInt(conn, "SELECT price FROM gig_ticket WHERE gigid=" + gigid + " AND pricetype='A'"), 40);
            checkInt(queryInt(conn, "SELECT count(*) FROM act_gig WHERE gigid=" + gigid), 3);

            // The line-up should match what we put in
            String[][] out = GigSystem.task1(conn, gigid);
            String[][] expected = {{"Join Division","20:00","20:30"},
                                {"The Selecter","20:30","21:10"},
                                {"ViewBee 40","21:30","21:50"}};
            checkInt(out.length, 3);
            for (int i = 0; i < 3; i++)
                for (int j = 0; j < 3; j++) checkValues(out[i][j], expected[i][j]);

            conn.close();
            return testTask2Invalid();   // also run the rejection test
        } catch (Exception e) {
            e.printStackTrace();
            try { conn.close(); } catch (Exception e2) { e2.printStackTrace(); }
            return false;
        }
    }

    public static boolean testTask2Invalid(){
        // Gap of 70 minutes before the third act (BR-2), so nothing may be stored
        LocalDateTime[] onDates = {
            LocalDateTime.of(2021, java.time.Month.DECEMBER, 2, 20, 0),
            LocalDateTime.of(2021, java.time.Month.DECEMBER, 2, 20, 30),
            LocalDateTime.of(2021, java.time.Month.DECEMBER, 2, 22, 20)};
        ActPerformanceDetails[] apd = {
            new ActPerformanceDetails(3, 20000, onDates[0], 30),
            new ActPerformanceDetails(4, 30000, onDates[1], 40),
            new ActPerformanceDetails(6, 10000, onDates[2], 20)};

        Connection conn = GigSystem.getSocketConnection();
        try {
            int gigsBefore   = queryInt(conn, "SELECT count(*) FROM gig");
            int actGigBefore = queryInt(conn, "SELECT count(*) FROM act_gig");
            int ticketsBefore = queryInt(conn, "SELECT count(*) FROM gig_ticket");

            GigSystem.task2(conn, venues[3], "Invalid Party", onDates[0], 40, apd);  // stack trace expected

            checkInt(queryInt(conn, "SELECT count(*) FROM gig"), gigsBefore);
            checkInt(queryInt(conn, "SELECT count(*) FROM act_gig"), actGigBefore);
            checkInt(queryInt(conn, "SELECT count(*) FROM gig_ticket"), ticketsBefore);
            conn.close();
            return true;
        } catch (Exception e) {
            e.printStackTrace();
            try { conn.close(); } catch (Exception e2) { e2.printStackTrace(); }
            return false;
        }
    }
    

    

    public static boolean testTask3(){
        int gigid = 24;
        String name = "B Simpson";
        String email = "bsimpson@testemail";

        Connection conn = GigSystem.getSocketConnection();
        try {
            int before = queryInt(conn, "SELECT count(*) FROM ticket");

            GigSystem.task3(conn, gigid, name, email, "A");
            checkInt(queryInt(conn, "SELECT count(*) FROM ticket"), before + 1);
            checkInt(queryInt(conn, "SELECT cost FROM ticket WHERE customeremail='" + email + "'"), 40);

            GigSystem.task3(conn, 9999, name, email, "A");       // gig doesn't exist
            GigSystem.task3(conn, gigid, name, email, "X");      // price type not offered
            GigSystem.task3(conn, gigid, "Other Name", email, "A"); // same email, different name
            checkInt(queryInt(conn, "SELECT count(*) FROM ticket"), before + 1);

            conn.close();
            return true;
        } catch (Exception e) {
            e.printStackTrace();
            try { conn.close(); } catch (Exception e2) { e2.printStackTrace(); }
            return false;
        }
    }

    public static boolean testTask4(){
        Connection conn = GigSystem.getSocketConnection();
        try {
            // --- Path 1: headliner cancels, so the whole gig is cancelled ---
            int ticketsBefore = queryInt(conn, "SELECT count(*) FROM ticket WHERE gigid=40");
            int paid = queryInt(conn, "SELECT count(*) FROM ticket WHERE gigid=40 AND cost > 0");
            int actGigBefore = queryInt(conn, "SELECT count(*) FROM act_gig WHERE gigid=40");
            int priceBefore = queryInt(conn, "SELECT SUM(price) FROM gig_ticket WHERE gigid=40");

            String[][] emails = GigSystem.task4(conn, 40, "Scalar Swift");
            String[][] expectedEmails = {{"c2 c2","c22cc@example.com"},{"d3 d3","d33dd@example.com"}};
            checkInt(emails.length, expectedEmails.length);
            for (int i = 0; i < emails.length; i++) {
                checkValues(emails[i][0], expectedEmails[i][0]);
                checkValues(emails[i][1], expectedEmails[i][1]);
            }
            checkInt(queryInt(conn, "SELECT count(*) FROM gig WHERE gigid=40 AND gigstatus='C'"), 1);
            checkInt(queryInt(conn, "SELECT count(*) FROM ticket WHERE gigid=40"), ticketsBefore);   // kept
            checkInt(queryInt(conn, "SELECT count(*) FROM ticket WHERE gigid=40 AND cost <> 0"), 0); // zeroed
            checkInt(queryInt(conn, "SELECT count(*) FROM act_gig WHERE gigid=40"), actGigBefore);    // kept
            checkInt(queryInt(conn, "SELECT SUM(price) FROM gig_ticket WHERE gigid=40"), priceBefore);// unchanged
            System.out.println("Gig 40: " + paid + " paid tickets zeroed");

            // --- Path 2: a middle act cancels, so times shift and the line-up is returned ---
            // Needs the valid gig from Task 2, so create it first
            LocalDateTime[] on = {
                LocalDateTime.of(2021, java.time.Month.NOVEMBER, 2, 20, 0),
                LocalDateTime.of(2021, java.time.Month.NOVEMBER, 2, 20, 30),
                LocalDateTime.of(2021, java.time.Month.NOVEMBER, 2, 21, 30)};
            GigSystem.task2(conn, venues[3], "Shift Party", on[0], 40, new ActPerformanceDetails[]{
                new ActPerformanceDetails(3, 20000, on[0], 30),
                new ActPerformanceDetails(4, 30000, on[1], 40),
                new ActPerformanceDetails(6, 10000, on[2], 20)});
            int gigid = queryInt(conn, "SELECT COALESCE(MAX(gigid),-1) FROM gig WHERE gigtitle='Shift Party'");

            String[][] lineup = GigSystem.task4(conn, gigid, "The Selecter");
            String[][] expected = {{"Join Division","20:00","20:30"},{"ViewBee 40","20:50","21:10"}};
            checkInt(lineup.length, 2);
            for (int i = 0; i < 2; i++)
                for (int j = 0; j < 3; j++) checkValues(lineup[i][j], expected[i][j]);
            checkInt(queryInt(conn, "SELECT count(*) FROM gig WHERE gigid=" + gigid + " AND gigstatus='G'"), 1);

            // --- Path 3: this removal would leave a 40 min interval, so the whole gig is cancelled ---
            // (Join Division 20:00-20:30, gap, Selecter, gap, ViewBee: removing the middle one
            //  from a gig with intervals either side must cancel; create such a gig by hand if you want to test it.)

            conn.close();
            return true;
        } catch (Exception e) {
            e.printStackTrace();
            try { conn.close(); } catch (Exception e2) { e2.printStackTrace(); }
            return false;
        }
    }

    public static boolean testTask5(){
        Connection conn = GigSystem.getSocketConnection();
        String[][] out = GigSystem.task5(conn);
        //This data should work for the main set of test data.
        int numTickets[] = {1600, 2000, 1525, 1225, 1650, 1525, 1300, 1850, 2023, 398, 1873, 1849, 1125, 1949, 1498, 1073, 1900, 399, 749, 1425, 697, 1098, 2875, 825, 1224, 1849, 1149, 1525, 1625, 1548, 850, 300, 524, 775, 1297, 2522, 1274, 1150, 2250, 1223, 1974, 950, 775, 525, 749, 1800, 1900, 973, 298, 2275};
        try{
            for(int i = 1; i < numTickets.length; i++){
                checkValues(out[i-1][0],String.valueOf(i));
                checkValues(out[i-1][1],String.valueOf(numTickets[i-1]));
            }
        }catch(Exception e){
            e.printStackTrace();
            try{
                conn.close();
            }catch(Exception e2){
                e2.printStackTrace();
            }
            return false;
        }
        try{
            conn.close();
        }catch(Exception e){
            e.printStackTrace();
        }
        return true;
    }

    public static boolean testTask6(){
        Connection conn = GigSystem.getSocketConnection();
        String[][] out = GigSystem.task6(conn);
        String[] acts = {"QLS","QLS","QLS","ViewBee 40","ViewBee 40","ViewBee 40","Scalar Swift","Scalar Swift","Scalar Swift","Scalar Swift",
        "Join Division","Join Division","Join Division","Join Division","The Selecter","The Selecter","The Selecter","The Where","The Where","The Where",
        "The Where","The Where"};
        String[] years = {"2018","2019","Total","2017","2018","Total","2017","2018","2019","Total","2016","2018","2020","Total","2017","2018","Total","2016","2017","2018","2020","Total"};
        String[] totals = {"2","1","3","3","1","4","3","1","1","5","2","2","3","7","4","4","8","1","3","5","4","13"};
        try{
            if(out.length != acts.length){
                throw new TestFailedException("Length " + out.length,"Length " + acts.length);
            }
            if(out[0].length != 3){
                throw new TestFailedException("Columns " + out[0].length, "3");
            }
            for(int i = 0; i < acts.length; i++){
                checkValues(out[i][0], acts[i]);
                checkValues(out[i][1], years[i]);
                checkValues(out[i][2], totals[i]);
            }
        }catch(Exception e){
            e.printStackTrace();
            try{
                conn.close();
            }catch(Exception e2){
                e2.printStackTrace();
            }
            return false;
        }
        try{
            conn.close();
        }catch(Exception e){
            e.printStackTrace();
        }
        return true;
    }

    public static boolean testTask7(){
        //In the test data the solution is...
        Connection conn = GigSystem.getSocketConnection();
        String[][] out = GigSystem.task7(conn);
        String[] acts = {"Join Division","QLS","Scalar Swift","Scalar Swift"};
        String[] customers = {"G Jones","[None]","G Jones", "J Smith"};
        try {
            if(out.length != acts.length){
                throw new TestFailedException("Length " + out.length,"Length " + acts.length);
            }
            if(out[0].length != 2){
                throw new TestFailedException("Columns " + out[0].length, "2");
            }
            for(int i = 0; i < acts.length; i++){
                checkValues(out[i][0],acts[i]);
                checkValues(out[i][1],customers[i]);
            }
        } catch (Exception e) {
            e.printStackTrace();
            try{
                conn.close();
            }catch(Exception e2){
                e2.printStackTrace();
            }
            return false;
        }
        try{
            conn.close();
        }catch(Exception e){
            e.printStackTrace();
        }
        return true;
    }

    public static boolean testTask8(){
        //In the test data the solution is...
        Connection conn = GigSystem.getSocketConnection();
        String[][] out = GigSystem.task8(conn);
        String[] venues = {"Arts Centre Theatre","Big Hall","Big Hall","Cinema","City Hall","Symphony Hall","Symphony Hall","Symphony Hall",
        "Symphony Hall","Symphony Hall","Symphony Hall","Town Hall","Town Hall","Village Green","Village Hall"};
        String[] acts = {"Join Division","The Where","Join Division","Join Division","Join Division","ViewBee 40","Scalar Swift","QLS","The Selecter","The Where",
        "Join Division","The Where","Join Division","Join Division","Join Division"};
        String[] seats = {"150","675","375","175","225","1275","1250","1225","1200","825","525","575","275","100","75"};
        try {
            if(out.length != acts.length){
                throw new TestFailedException("Length " + out.length,"Length " + acts.length);
            }
            if(out[0].length != 3){
                throw new TestFailedException("Columns " + out[0].length, "3");
            }
            for(int i = 0; i < acts.length; i++){
                checkValues(out[i][0],venues[i]);
                checkValues(out[i][1],acts[i]);
                checkValues(out[i][2],seats[i]);
            }
            try{
                conn.close();
            }catch(Exception e){
                e.printStackTrace();
            }
            return true;
        } catch (Exception e) {
            e.printStackTrace();
            try{
                conn.close();
            }catch(Exception e2){
                e2.printStackTrace();
            }
            return false;
        }
    }
    
    //Make your own if you like, these are based on local theatres
    static String[] venues = {"Big Hall","Arts Centre Theatre","City Hall","Village Green","Village Hall","Cinema","Symphony Hall","Town Hall"};

    /** 
    * This method generates an SQL file that you can use to populate the database
    * Note we are outputing statements rather than using JDBC
    * Do not confuse this method with the prepared statements you should be writing in the other file
    * In GigSystem.java, you must use JDBC methods rather than generating SQL files like this
    */
    private static void generateTestDataMain(int seednum) throws SQLException{
        Random rn = null;
        if(seednum == -1){
            rn = new Random();
        }else{
            rn = new Random(seednum);
        }        

        Act[] acts = generateActs(rn);

        int numGigs = 50;
        int[] ticketPrice = new int[numGigs];

        for(int i = 0; i < acts.length; i++){
            System.out.format("INSERT INTO ACT (actid, actname, genre, standardfee) VALUES(%d,'%s','Music',%d);\n",i+1,acts[i].actName,acts[i].standardFee);
        }
        
        for(int i = 0; i < venues.length; i++){
            //The venues intentionally have a very low capacity to make it easier to test capacity without having loads of tickets to worry about!
            System.out.format("INSERT INTO VENUE (venueid, venuename, hirecost, capacity) VALUES (%d,'%s',%d,%d);\n",i+1,venues[i],1000*(1+rn.nextInt(20)),1+rn.nextInt(20));
        }

        for(int i = 0; i < numGigs; i++){
            ticketPrice[i] = 10 * (rn.nextInt(10)+1);
            //Although for now we can assume each ticket costs £40
            ticketPrice[i] = 40;
            int year = 2016 + rn.nextInt(5);
            int month = 1 + rn.nextInt(11);
            //Note this isn't evenly distributed, only considering up to 28th of each month
            int day = 1 + rn.nextInt(28);
            int time = 18 + rn.nextInt(3);
            GregorianCalendar gc = new GregorianCalendar();
            SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm");
            gc.set(year,month,day,time,0);
            sdf.setCalendar(gc);
            Date gigStartDate = gc.getTime();
            System.out.format("INSERT INTO GIG (gigid, venueid, gigtitle, gigdatetime, gigstatus) VALUES (%d,%d,'%s','%s','G');\n",(i+1),(1+rn.nextInt(venues.length)),"Test title",sdf.format(gigStartDate));

            int totalDuration = 0;
            boolean enoughActs = false;
            while(totalDuration < 180 && !enoughActs){
                int actID = 1+rn.nextInt(acts.length);
                int duration = 20 + (10 * rn.nextInt(7));
                Date onDate = new Date(gigStartDate.getTime() + totalDuration * 60 * 1000);

                //If you want to test what happens when there is a gap of more than 15 minutes, modify the below line
                int gap = 5 * rn.nextInt(4);
                totalDuration = totalDuration + duration + gap;
                if(rn.nextInt(3) == 0){
                    enoughActs = true;
                }
                System.out.format("INSERT INTO ACT_GIG (actid, gigid, actgigfee, ontime, duration) VALUES(%d,%d,%d,'%s',%d);\n",actID,(i+1),acts[actID - 1].standardFee,sdf.format(onDate),duration);
            }

            System.out.format("INSERT INTO GIG_TICKET (gigid, pricetype, price) VALUES(%d,'A',%d);\n",(i+1),ticketPrice[i]);
        }

        int numCustomers = 10;

        //You can make more imaginitive customer names if you like
        Customer customers[] = new Customer[numCustomers];
        for(int i = 0; i < numCustomers; i++){
            String fname = Character.toString((char)(97+(i%26))) + i;
            String lname = Character.toString((char)(97+(i%26))) + i;
            String name = fname + " " + lname;
            String email = Integer.toString(i) + Character.toString((char)(97+(i%26))) + Character.toString((char)(97+(i%26)));
            customers[i] = new Customer(name,email);
        }
        
        for(int i = 0; i < 40; i++){
            int custID = rn.nextInt(10);
            int gigID = rn.nextInt(50) + 1;
            System.out.format("INSERT INTO TICKET (ticketid,gigid,CustomerName,CustomerEmail,pricetype,cost) VALUES (DEFAULT,%d,'%s','%s','A',%d);\n",gigID,customers[custID].name,customers[custID].email,ticketPrice[gigID-1]);
        }

    }

    public static Act[] generateActs(Random r){
        //Feel free to add/change act names
        String[] acts = {"QLS", "The Where", "Join Division", "The Selecter", "Scalar Swift", "ViewBee 40"};
        Act[] allActs = new Act[acts.length];
        for(int i = 0; i < acts.length; i++){
            allActs[i] = new Act(r,acts[i]);
        }
        return allActs;
    }

    private static void checkValues(String provided, String expected) throws TestFailedException{
        if(!provided.equals(expected)){
            throw new TestFailedException(provided, expected);
        }
    } 

    // Runs a query that returns one integer (-1 if no row)
    private static int queryInt(Connection conn, String sql) throws SQLException {
        try (java.sql.Statement st = conn.createStatement();
            java.sql.ResultSet rs = st.executeQuery(sql)) {
            return rs.next() ? rs.getInt(1) : -1;
        }
    }

    private static void checkInt(int actual, int expected) throws TestFailedException {
        checkValues(String.valueOf(actual), String.valueOf(expected));
    }
}

class Act{
    public int standardFee;
    public String actName;
    Act(Random r, String name){
        standardFee = 1000 * (1+ r.nextInt(40));
        actName = name;
    }
}

class Customer{
    public String name;
    public String email;
    Customer(String name, String email){
        this.name = name;
        this.email = email;
    }   
}
