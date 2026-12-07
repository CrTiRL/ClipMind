-- Redis TIME avoids client clock skew; all mutations are atomic.
local nowParts = redis.call('TIME')
local now = tonumber(nowParts[1]) + tonumber(nowParts[2]) / 1000000
local capacity = tonumber(ARGV[1])
local rate = tonumber(ARGV[2])
local last = tonumber(redis.call('HGET', KEYS[1], 'last_time')) or now
local tokens = tonumber(redis.call('HGET', KEYS[1], 'tokens')) or capacity
tokens = math.min(capacity, tokens + math.max(0, now - last) * rate)
local allowed = 0
if tokens >= 1 then
  tokens = tokens - 1
  allowed = 1
end
redis.call('HSET', KEYS[1], 'last_time', now, 'tokens', tokens)
redis.call('EXPIRE', KEYS[1], 60)
return allowed
