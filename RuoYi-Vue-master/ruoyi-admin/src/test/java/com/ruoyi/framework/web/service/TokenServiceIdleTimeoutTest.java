package com.ruoyi.framework.web.service;

import com.ruoyi.common.constant.CacheConstants;
import com.ruoyi.common.constant.Constants;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.common.core.redis.RedisCache;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import jakarta.servlet.http.HttpServletRequest;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.TimeUnit;

/** 无 Redis/服务连接：校验实际续期方法与登录读取，放在依赖 framework 的 admin 测试模块。 */
public class TokenServiceIdleTimeoutTest
{
    public static void main(String[] args) throws Exception
    {
        String config = Files.readString(Path.of("RuoYi-Vue-master/ruoyi-admin/src/main/resources/application.yml"));
        var expiry = java.util.regex.Pattern.compile("(?m)^  expireTime: *(\\d+)").matcher(config);
        assert expiry.find() && Integer.parseInt(expiry.group(1)) == 60 : "登录闲置时长必须配置为60分钟";
        var values = new HashMap<String, Object>();
        var writes = new ArrayList<String>();
        var cache = new RedisCache() {
            @Override public <T> void setCacheObject(String key, T value, Integer timeout, TimeUnit unit) {
                assert timeout == 60 && unit == TimeUnit.MINUTES : "会话和账号映射均须续期60分钟";
                values.put(key, value); writes.add(key);
            }
            @Override @SuppressWarnings("unchecked") public <T> T getCacheObject(String key) { return (T) values.get(key); }
        };
        var service = new TokenService();
        String secret = Base64.getEncoder().encodeToString(new byte[64]);
        for (var entry : Map.<String, Object>of("expireTime", 60, "redisCache", cache, "header", "Authorization", "secret", secret).entrySet()) {
            var field = TokenService.class.getDeclaredField(entry.getKey()); field.setAccessible(true); field.set(service, entry.getValue());
        }
        var user = new LoginUser(); user.setUserId(7L); user.setToken("idle-check-session");
        String sessionKey = CacheConstants.LOGIN_TOKEN_KEY + user.getToken();
        for (int remaining : new int[]{60, 40, 5}) {
            user.setExpireTime(System.currentTimeMillis() + TimeUnit.MINUTES.toMillis(remaining));
            long before = System.currentTimeMillis();
            writes.clear();
            service.verifyToken(user);
            long after = System.currentTimeMillis();
            assert user.getExpireTime() >= before + TimeUnit.HOURS.toMillis(1);
            assert user.getExpireTime() <= after + TimeUnit.HOURS.toMillis(1);
            assert writes.equals(List.of(sessionKey, "login_user_id:7")) : "每次请求均续期，不能等到仅剩20分钟";
            assert values.get(sessionKey) == user && values.get("login_user_id:7").equals(user.getToken());
        }
        String jwt = Jwts.builder().setClaims(Map.of(Constants.LOGIN_USER_KEY, user.getToken()))
            .signWith(SignatureAlgorithm.HS512, secret).compact();
        var request = (HttpServletRequest) Proxy.newProxyInstance(TokenServiceIdleTimeoutTest.class.getClassLoader(),
            new Class<?>[]{HttpServletRequest.class}, (proxy, method, arguments) -> method.getName().equals("getHeader") ? "Bearer " + jwt : null);
        assert service.getLoginUser(request) == user : "有效会话正常读取";
        values.remove(sessionKey); // 模拟 Redis 在连续闲置60分钟后删除会话。
        writes.clear();
        assert service.getLoginUser(request) == null : "缓存过期后，即使JWT签名有效也必须重新登录";
        assert writes.isEmpty() : "过期会话不能被读取操作复活";
        System.out.println("PASS: configured 60-minute timeout, every-request renewal, matching session/account TTLs and expired-session rejection (no Redis connection).");
    }
}
