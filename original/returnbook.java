import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Scanner;

public class returnbook {
    public static void main(String[] args) {
        Scanner sc=new Scanner(System.in);
        System.out.print("Enter BookID : ");
        String BookID=sc.nextLine();
        String Query=String.format("DELETE FROM borrowedbooks WHERE BookID='%s'",BookID);
        try{
            Connection conn= DriverManager.getConnection(
                    "jdbc:mysql://localhost:3306",
                    "root",
                    "DBClass"
            );
            Statement stmt = conn.createStatement();
            stmt.executeUpdate("use libraryDB");
            int result=stmt.executeUpdate(Query);
            if(result==0){
                System.out.println("Return Failed");
            }
            else
                System.out.println("Return Success");
            conn.close();
        }catch(SQLException e){
            System.out.println("Return Failed");
        }
    }
}
