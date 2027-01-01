package com.zhiwen.common.redis.service;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.BoundSetOperations;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.HashOperations;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.RedisOperations;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.SessionCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.ZSetOperations.TypedTuple;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

/**
 * spring redis 工具类
 *
 * @author zhiwen
 **/
@SuppressWarnings(value = { "unchecked", "rawtypes" })
@Component
public class RedisService
{
    @Autowired
    public RedisTemplate redisTemplate;

    @Autowired(required = false)
    private StringRedisTemplate stringRedisTemplate;

    private static final DefaultRedisScript<Long> ATOMIC_INCR_EXPIRE_SCRIPT = new DefaultRedisScript<>(
            "local v = redis.call('INCR', KEYS[1]); "
          + "local pttl = redis.call('PTTL', KEYS[1]); "
          + "if v == 1 or pttl < 0 then redis.call('PEXPIRE', KEYS[1], ARGV[1]); end; "
          + "return v;",
            Long.class);

    private static final DefaultRedisScript<Long> ATOMIC_RELEASE_LOCK_SCRIPT = new DefaultRedisScript<>(
            "if redis.call('GET', KEYS[1]) == ARGV[1] then "
          + "return redis.call('DEL', KEYS[1]); else return 0; end;",
            Long.class);

    private static final DefaultRedisScript<String> ATOMIC_GET_DELETE_SCRIPT = new DefaultRedisScript<>(
            "local v = redis.call('GET', KEYS[1]); "
          + "if v then redis.call('DEL', KEYS[1]); end; "
          + "return v;",
            String.class);

    private static final DefaultRedisScript<Long> ATOMIC_LPUSH_TRIM_SCRIPT = new DefaultRedisScript<>(
            "redis.call('LPUSH', KEYS[1], ARGV[1]); "
          + "redis.call('LTRIM', KEYS[1], 0, tonumber(ARGV[2]) - 1); "
          + "if tonumber(ARGV[3]) > 0 then redis.call('PEXPIRE', KEYS[1], ARGV[3]); end; "
          + "return redis.call('LLEN', KEYS[1]);",
            Long.class);

    /**
     * 缓存基本的对象，Integer、String、实体类等
     *
     * @param key 缓存的键值
     * @param value 缓存的值
     */
    public <T> void setCacheObject(final String key, final T value)
    {
        redisTemplate.opsForValue().set(key, value);
    }

    /**
     * 缓存基本的对象，Integer、String、实体类等
     *
     * @param key 缓存的键值
     * @param value 缓存的值
     * @param timeout 时间
     * @param timeUnit 时间颗粒度
     */
    public <T> void setCacheObject(final String key, final T value, final Long timeout, final TimeUnit timeUnit)
    {
        redisTemplate.opsForValue().set(key, value, timeout, timeUnit);
    }

    /**
     * 原子递增计数，并在第一次创建或丢失 TTL 时通过 Lua 原子设置过期时间（杜绝永久锁死）。
     */
    public long increment(final String key, final long timeout, final TimeUnit timeUnit)
    {
        if (timeout <= 0 || timeUnit == null)
        {
            Long value = redisTemplate.opsForValue().increment(key, 1L);
            return value == null ? 0L : value;
        }
        long ttlMs = Math.max(1L, timeUnit.toMillis(timeout));
        if (stringRedisTemplate != null)
        {
            Long value = stringRedisTemplate.execute(ATOMIC_INCR_EXPIRE_SCRIPT,
                    Collections.singletonList(key), String.valueOf(ttlMs));
            return value == null ? 0L : value;
        }
        Long value = redisTemplate.opsForValue().increment(key, 1L);
        if (value != null)
        {
            Long expire = redisTemplate.getExpire(key);
            if (value == 1L || expire == null || expire < 0)
            {
                redisTemplate.expire(key, ttlMs, TimeUnit.MILLISECONDS);
            }
        }
        return value == null ? 0L : value;
    }

    /**
     * 原子释放分布式锁（Lua 比对锁值，严防误删他人持有的锁）
     */
    public boolean releaseLock(final String key, final String ownerToken)
    {
        if (key == null || ownerToken == null)
        {
            return false;
        }
        if (stringRedisTemplate != null)
        {
            Long res = stringRedisTemplate.execute(ATOMIC_RELEASE_LOCK_SCRIPT,
                    Collections.singletonList(key), ownerToken);
            return Long.valueOf(1L).equals(res);
        }
        Object current = redisTemplate.opsForValue().get(key);
        if (ownerToken.equals(current))
        {
            return Boolean.TRUE.equals(redisTemplate.delete(key));
        }
        return false;
    }

    /**
     * 原子抢占字符串锁（使用 StringRedisTemplate 确保存取序列化与 Lua releaseLock 一致）
     */
    public boolean tryLock(final String key, final String ownerToken, final long timeout, final TimeUnit timeUnit)
    {
        if (key == null || ownerToken == null)
        {
            return false;
        }
        if (stringRedisTemplate != null)
        {
            return Boolean.TRUE.equals(stringRedisTemplate.opsForValue().setIfAbsent(key, ownerToken, timeout, timeUnit));
        }
        return Boolean.TRUE.equals(redisTemplate.opsForValue().setIfAbsent(key, ownerToken, timeout, timeUnit));
    }

    /**
     * 原子读取并删除键（防止验证码并发重放）
     */
    public String getAndDelete(final String key)
    {
        if (key == null)
        {
            return null;
        }
        if (stringRedisTemplate != null)
        {
            return stringRedisTemplate.execute(ATOMIC_GET_DELETE_SCRIPT, Collections.singletonList(key));
        }
        Object val = redisTemplate.opsForValue().getAndDelete(key);
        return val == null ? null : String.valueOf(val);
    }

    /**
     * 原子 LPUSH + LTRIM + EXPIRE（避免 setCacheList 无限 RPUSH 造成 Redis BigKey）
     */
    public void pushAndTrimList(final String key, final String jsonValue, final int maxLen, final long timeout, final TimeUnit unit)
    {
        if (key == null || jsonValue == null || maxLen <= 0)
        {
            return;
        }
        long ttlMs = (timeout > 0 && unit != null) ? unit.toMillis(timeout) : -1L;
        if (stringRedisTemplate != null)
        {
            stringRedisTemplate.execute(ATOMIC_LPUSH_TRIM_SCRIPT,
                    Collections.singletonList(key), jsonValue, String.valueOf(maxLen), String.valueOf(ttlMs));
            return;
        }
        redisTemplate.opsForList().leftPush(key, jsonValue);
        redisTemplate.opsForList().trim(key, 0, maxLen - 1L);
        if (ttlMs > 0)
        {
            redisTemplate.expire(key, ttlMs, TimeUnit.MILLISECONDS);
        }
    }

    /**
     * 非阻塞 SCAN 枚举匹配键（严禁在线上高频路径使用阻塞 KEYS *）
     */
    public List<String> scanKeys(final String pattern, final int maxCount)
    {
        if (pattern == null || maxCount <= 0)
        {
            return Collections.emptyList();
        }
        List<String> result = new ArrayList<>();
        ScanOptions options = ScanOptions.scanOptions().match(pattern).count(Math.min(maxCount, 200)).build();
        redisTemplate.execute((RedisCallback<Void>) connection -> {
            try (Cursor<byte[]> cursor = connection.keyCommands().scan(options))
            {
                while (cursor.hasNext() && result.size() < maxCount)
                {
                    result.add(new String(cursor.next(), java.nio.charset.StandardCharsets.UTF_8));
                }
            }
            return null;
        });
        return result;
    }

    /**
     * 批量读取缓存对象（消除逐键 N+1 Redis GET）
     */
    public <T> List<T> multiGet(final Collection<String> keys)
    {
        if (keys == null || keys.isEmpty())
        {
            return Collections.emptyList();
        }
        return redisTemplate.opsForValue().multiGet(keys);
    }

    /**
     * 发布 Redis Pub/Sub 消息（采用纯文本避免 JSON 引号包裹）
     */
    public void publish(final String channel, final String message)
    {
        if (channel == null || message == null)
        {
            return;
        }
        if (stringRedisTemplate != null)
        {
            stringRedisTemplate.convertAndSend(channel, message);
        }
        else
        {
            redisTemplate.convertAndSend(channel, message);
        }
    }

    /**
     * 设置有效时间
     *
     * @param key Redis键
     * @param timeout 超时时间
     * @return true=设置成功；false=设置失败
     */
    public boolean expire(final String key, final long timeout)
    {
        return expire(key, timeout, TimeUnit.SECONDS);
    }

    /**
     * 设置有效时间
     *
     * @param key Redis键
     * @param timeout 超时时间
     * @param unit 时间单位
     * @return true=设置成功；false=设置失败
     */
    public boolean expire(final String key, final long timeout, final TimeUnit unit)
    {
        return redisTemplate.expire(key, timeout, unit);
    }

    /**
     * 获取有效时间
     *
     * @param key Redis键
     * @return 有效时间
     */
    public long getExpire(final String key)
    {
        return redisTemplate.getExpire(key);
    }

    /**
     * 判断 key是否存在
     *
     * @param key 键
     * @return true 存在 false不存在
     */
    public Boolean hasKey(String key)
    {
        return redisTemplate.hasKey(key);
    }

    /**
     * 获得缓存的基本对象。
     *
     * @param key 缓存键值
     * @return 缓存键值对应的数据
     */
    public <T> T getCacheObject(final String key)
    {
        ValueOperations<String, T> operation = redisTemplate.opsForValue();
        return operation.get(key);
    }

    /**
     * 删除单个对象
     *
     * @param key
     */
    public boolean deleteObject(final String key)
    {
        return redisTemplate.delete(key);
    }

    /**
     * 删除集合对象
     *
     * @param collection 多个对象
     * @return
     */
    public boolean deleteObject(final Collection collection)
    {
        return redisTemplate.delete(collection) > 0;
    }

    /**
     * 缓存List数据
     *
     * @param key 缓存的键值
     * @param dataList 待缓存的List数据
     * @return 缓存的对象
     */
    public <T> long setCacheList(final String key, final List<T> dataList)
    {
        Long count = redisTemplate.opsForList().rightPushAll(key, dataList);
        return count == null ? 0 : count;
    }

    /**
     * 获得缓存的list对象
     *
     * @param key 缓存的键值
     * @return 缓存键值对应的数据
     */
    public <T> List<T> getCacheList(final String key)
    {
        return redisTemplate.opsForList().range(key, 0, -1);
    }

    /**
     * 缓存Set
     *
     * @param key 缓存键值
     * @param dataSet 缓存的数据
     * @return 缓存数据的对象
     */
    public <T> BoundSetOperations<String, T> setCacheSet(final String key, final Set<T> dataSet)
    {
        BoundSetOperations<String, T> setOperation = redisTemplate.boundSetOps(key);
        Iterator<T> it = dataSet.iterator();
        while (it.hasNext())
        {
            setOperation.add(it.next());
        }
        return setOperation;
    }

    /**
     * 获得缓存的set
     *
     * @param key
     * @return
     */
    public <T> Set<T> getCacheSet(final String key)
    {
        return redisTemplate.opsForSet().members(key);
    }

    /**
     * 缓存Map
     *
     * @param key
     * @param dataMap
     */
    public <T> void setCacheMap(final String key, final Map<String, T> dataMap)
    {
        if (dataMap != null) {
            redisTemplate.opsForHash().putAll(key, dataMap);
        }
    }

    /**
     * 获得缓存的Map
     *
     * @param key
     * @return
     */
    public <T> Map<String, T> getCacheMap(final String key)
    {
        return redisTemplate.opsForHash().entries(key);
    }

    /**
     * 往Hash中存入数据
     *
     * @param key Redis键
     * @param hKey Hash键
     * @param value 值
     */
    public <T> void setCacheMapValue(final String key, final String hKey, final T value)
    {
        redisTemplate.opsForHash().put(key, hKey, value);
    }

    /**
     * 获取Hash中的数据
     *
     * @param key Redis键
     * @param hKey Hash键
     * @return Hash中的对象
     */
    public <T> T getCacheMapValue(final String key, final String hKey)
    {
        HashOperations<String, String, T> opsForHash = redisTemplate.opsForHash();
        return opsForHash.get(key, hKey);
    }

    /**
     * 获取多个Hash中的数据
     *
     * @param key Redis键
     * @param hKeys Hash键集合
     * @return Hash对象集合
     */
    public <T> List<T> getMultiCacheMapValue(final String key, final Collection<Object> hKeys)
    {
        return redisTemplate.opsForHash().multiGet(key, hKeys);
    }

    /**
     * 删除Hash中的某条数据
     *
     * @param key Redis键
     * @param hKey Hash键
     * @return 是否成功
     */
    public boolean deleteCacheMapValue(final String key, final String hKey)
    {
        return redisTemplate.opsForHash().delete(key, hKey) > 0;
    }

    /**
     * 获得缓存的基本对象列表（改为非阻塞 SCAN 限流扫描，避免 KEYS * 阻塞主线程）
     *
     * @param pattern 字符串前缀
     * @return 对象列表
     */
    public Collection<String> keys(final String pattern)
    {
        return scanKeys(pattern, 2000);
    }

    /**
     * 原子递减
     *
     * @param key 缓存键
     * @param delta 递减值
     * @return 递减后的数值
     */
    public long decrement(final String key, final long delta)
    {
        Long value = redisTemplate.opsForValue().decrement(key, delta);
        return value == null ? 0L : value;
    }

    /**
     * 原子递减（默认步长1）
     *
     * @param key 缓存键
     * @return 递减后的数值
     */
    public long decrement(final String key)
    {
        return decrement(key, 1L);
    }

    /**
     * 分布式锁 / 防重互斥写入 (setNX)
     *
     * @param key 缓存键
     * @param value 缓存值
     * @param timeout 超时时间
     * @param timeUnit 时间单位
     * @return true=获取成功并写入；false=已存在
     */
    public <T> Boolean setCacheObjectIfAbsent(final String key, final T value, final Long timeout, final TimeUnit timeUnit)
    {
        return redisTemplate.opsForValue().setIfAbsent(key, value, timeout, timeUnit);
    }

    /**
     * 向 Set 集合中添加成员
     */
    public Long sAdd(final String key, final Object... values)
    {
        return redisTemplate.opsForSet().add(key, values);
    }

    /**
     * 判断元素是否为 Set 集合成员
     */
    public Boolean sIsMember(final String key, final Object value)
    {
        return redisTemplate.opsForSet().isMember(key, value);
    }

    /**
     * 从 Set 集合中移除成员
     */
    public Long sRemove(final String key, final Object... values)
    {
        return redisTemplate.opsForSet().remove(key, values);
    }

    /**
     * 获取 Set 集合成员数量
     */
    public Long sCard(final String key)
    {
        return redisTemplate.opsForSet().size(key);
    }

    /**
     * 向 Sorted Set (ZSet) 添加成员与分值
     */
    public Boolean zAdd(final String key, final Object value, final double score)
    {
        return redisTemplate.opsForZSet().add(key, value, score);
    }

    /**
     * 原子增加 ZSet 成员分值
     */
    public Double zIncrementScore(final String key, final Object value, final double delta)
    {
        return redisTemplate.opsForZSet().incrementScore(key, value, delta);
    }

    /**
     * 倒序获取 ZSet 成员列表（带分值）
     */
    public Set<TypedTuple<Object>> zReverseRangeWithScores(final String key, final long start, final long end)
    {
        return redisTemplate.opsForZSet().reverseRangeWithScores(key, start, end);
    }

    /**
     * 倒序获取 ZSet 成员列表
     */
    public Set<Object> zReverseRange(final String key, final long start, final long end)
    {
        return redisTemplate.opsForZSet().reverseRange(key, start, end);
    }

    /**
     * 获取 ZSet 成员当前分值
     */
    public Double zScore(final String key, final Object value)
    {
        return redisTemplate.opsForZSet().score(key, value);
    }

    /**
     * 获取 ZSet 集合元素总数
     */
    public Long zCard(final String key)
    {
        return redisTemplate.opsForZSet().zCard(key);
    }

    /**
     * 批量管道判断多个 Set 键中是否包含指定成员（自动复用 RedisTemplate 序列化器，1 次 RTT）
     */
    public List<Object> sIsMemberBatch(final List<String> keys, final Object value)
    {
        if (keys == null || keys.isEmpty())
        {
            return java.util.Collections.emptyList();
        }
        return redisTemplate.executePipelined(new SessionCallback<Object>()
        {
            @Override
            public Object execute(RedisOperations operations)
            {
                for (String key : keys)
                {
                    operations.opsForSet().isMember(key, value);
                }
                return null;
            }
        });
    }
}
