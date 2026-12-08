import java.sql.*;
import java.util.Scanner;

public class DBtest {
    public static void main(String[] args) {
        Scanner sc=new Scanner(System.in);
        System.out.print("Enter book title to search : ");
        String title=sc.nextLine();
        StringBuilder Query = new StringBuilder();
        Query.append("SELECT a.BookID,a.Title,a.Author,a.Publisher,b.GenreName,a.ISBN,a.StorageRoom,c.BookID,d.BookID ");
        Query.append("FROM books AS a ");
        Query.append("LEFT JOIN bookgenres AS b ON a.GenreID=b.GenreID ");
        Query.append("LEFT JOIN borrowedbooks AS c ON a.BookID=c.BookID ");
        Query.append("LEFT JOIN unborrowablebooks AS d ON a.BookID=d.BookID ");
        String Query3=String.format("WHERE Title= '%s'",title);
        Query.append(Query3);
        try{
            Connection conn= DriverManager.getConnection(
                    "jdbc:mysql://localhost:3306",
                    "root",
                    "DBClass"
            );
            Statement stmt = conn.createStatement();
            stmt.executeUpdate("use librarydb");
            ResultSet rs=stmt.executeQuery(Query.toString());
            System.out.printf("%-15s%-20s%-20s%-15s%-15s%-15s%-15s%7s\n","bookID","Title","Author","Publisher","Genre",
                    "ISBN","Storage","Borrow");
            while(rs.next()){
                String myVal;
                if(rs.getString(8)==null&&rs.getString(9)==null){
                    myVal="O   ";
                }
                else
                    myVal="X  ";
                System.out.printf("%-15s%-20s%-20s%-15s%-15s%-15s%-15s%7s\n",rs.getString(1),rs.getString(2),
                        rs.getString(3),rs.getString(4),rs.getString(5),rs.getString(6),
                        rs.getString(7),myVal);
            }
            rs.close();
            conn.close();
        }catch(SQLException e) {
            throw new RuntimeException(e);
        }
    }
}

