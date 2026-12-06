-- KEYS: voucher stock, purchasing users, pending Kafka events.
-- ARGV: user ID, order JSON, request time in milliseconds.
local stock = tonumber(redis.call('GET', KEYS[1]))
if not stock or stock <= 0 then
    return 1
end

if redis.call('SISMEMBER', KEYS[2], ARGV[1]) == 1 then
    return 2
end

redis.call('ZADD', KEYS[3], ARGV[3], ARGV[2])
redis.call('DECR', KEYS[1])
redis.call('SADD', KEYS[2], ARGV[1])
return 0
