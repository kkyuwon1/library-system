import java.sql.*;
import java.util.Scanner;

public class newBook {
    public static void main(String[] args) {
        Scanner sc=new Scanner(System.in);
        System.out.print("Enter BookID : ");
        String BookID = sc.nextLine();
        System.out.print("Enter book title : ");
        String Title = sc.nextLine();
        System.out.print("Enter author : ");
        String author = sc.nextLine();
        System.out.print("Enter publisher : ");
        String pub = sc.nextLine();
        System.out.print("Enter genreID : ");
        String genreID = sc.nextLine();
        System.out.print("Enter ISBN : ");
        String ISBN = sc.nextLine();
        System.out.print("Enter storage room : ");
        String Storage=sc.nextLine();
        String Query = String.format("INSERT INTO books\n" +
                "VALUES('%s',%s,'%s','%s','%s','%s',%s)",BookID,ISBN,Title,author,pub,Storage,genreID);
        try{
            Connection conn=DriverManager.getConnection(
                    "jdbc:mysql://localhost:3306",
                    "root",
                    "DBClass"
            );
            Statement stmt = conn.createStatement();
            stmt.executeUpdate("use librarydb");
            int result=stmt.executeUpdate(Query);
            if(result==0){
                System.out.println("Register Failed");
            }
            else
                System.out.println("Register Success");
            conn.close();
        }catch(SQLException e){
            System.out.println("Register Failed");
        }
    }
}
