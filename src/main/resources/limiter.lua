-- KEYS: one ZSet per quota.
-- ARGV: unique request member, followed by window in ms and limit for each key.
-- Return 0 on success or the 1-based index of the first exceeded quota.
if redis.replicate_commands then
    redis.replicate_commands()
end
local time = redis.call('TIME')
local now = tonumber(time[1]) * 1000 + math.floor(tonumber(time[2]) / 1000)

for i, key in ipairs(KEYS) do
    local window = tonumber(ARGV[i * 2])
    local limit = tonumber(ARGV[i * 2 + 1])
    redis.call('ZREMRANGEBYSCORE', key, '-inf', now - window)
    if redis.call('ZCARD', key) >= limit then
        return i
    end
end

for i, key in ipairs(KEYS) do
    redis.call('ZADD', key, now, ARGV[1])
    redis.call('PEXPIRE', key, tonumber(ARGV[i * 2]))
end
return 0
