/** 测试辅助：给用户 1 签发一枚 7 天有效的 rememberMe Cookie（HTTP 实测用） */
public class GenToken {
    public static void main(String[] args) {
        long uid = args.length > 0 ? Long.parseLong(args[0]) : 1;
        System.out.println(com.dong.util.RememberToken.issue(uid));
    }
}
