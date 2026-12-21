import com.dong.entity.User;
import com.dong.util.CompatBeanProcessor;
import org.apache.commons.dbutils.BasicRowProcessor;
import org.apache.commons.dbutils.QueryRunner;
import org.apache.commons.dbutils.handlers.BeanHandler;
import org.apache.commons.dbutils.handlers.ScalarHandler;

import java.io.InputStream;
import java.math.BigInteger;
import java.sql.Connection;
import java.sql.DriverManager;
import java.util.Properties;

/** 直连本机 MySQL 验证 CompatBeanProcessor：插入测试用户 -> 按 openid 查询装配 -> 清理 */
public class CompatTest {
    public static void main(String[] args) throws Exception {
        Properties p = new Properties();
        try (InputStream in = CompatTest.class.getClassLoader().getResourceAsStream("druid.properties")) {
            p.load(in);
        }
        String url = p.getProperty("url");
        String user = p.getProperty("username");
        String pass = p.getProperty("password");

        QueryRunner runner = new QueryRunner();
        BeanHandler<User> handler = new BeanHandler<>(User.class, new BasicRowProcessor(new CompatBeanProcessor()));
        String cols = "id, openid, nickname, avatar, gender, qq_number AS qqNumber, status, " +
                "last_login_at AS lastLoginAt, created_at AS createdAt, updated_at AS updatedAt ";

        try (Connection conn = DriverManager.getConnection(url, user, pass)) {
            // 1. 插入测试用户
            BigInteger id = runner.insert(conn,
                    "INSERT INTO user (openid, nickname, avatar, gender, qq_number, last_login_at) " +
                    "VALUES (?, ?, ?, ?, ?, NOW())",
                    new ScalarHandler<>(), "TEST_OPENID_001", "测试用户", "http://example.com/a.png", "男", "10001");
            System.out.println("插入成功 id=" + id);

            // 2. 查询装配（之前就是这一步报 LocalDateTime -> Date）
            User u = runner.query(conn, "SELECT " + cols + "FROM user WHERE openid = ?", handler, "TEST_OPENID_001");
            System.out.println("查询装配成功: nickname=" + u.getNickname()
                    + ", lastLoginAt=" + u.getLastLoginAt()
                    + " (" + u.getLastLoginAt().getClass().getSimpleName() + ")"
                    + ", createdAt=" + u.getCreatedAt());

            // 3. 清理测试数据
            runner.update(conn, "DELETE FROM user WHERE openid = ?", "TEST_OPENID_001");
            System.out.println("测试数据已清理，全部通过 ✔");
        }
    }
}
