#!/usr/bin/env lua
-- FR Router Setup (এফ আর রাউটার সেটআপ)
-- On-Router Lightweight REST API (Lua 5.1 / OpenWrt uhttpd CGI)

local DB_PATH = os.getenv("FR_DB_PATH") or "/etc/fr-router/fr_router.db"
local TRAFFIC_SH = os.getenv("FR_TRAFFIC_SH") or "/etc/fr-router/scripts/fr-traffic.sh"
local UCI_SH = os.getenv("FR_UCI_SH") or "/etc/fr-router/scripts/fr-uci.sh"
local WG_SH = os.getenv("FR_WG_SH") or "/etc/fr-router/scripts/fr-wg.sh"
local APK_PATH = os.getenv("FR_USER_APK_PATH") or "/www/fr-portal/FR-Router-Setup-User.apk"
local ARP_FILE = os.getenv("FR_ARP_FILE") or "/proc/net/arp"
local DRY_RUN = os.getenv("FR_DRY_RUN") == "1"

-- ============================================================================
-- Pure Lua 5.1 Bitwise & SHA-256 Implementation (Zero External Dependencies)
-- ============================================================================
local MOD32 = 4294967296

local function band(a, b)
    local res, bit = 0, 1
    a = a % MOD32
    b = b % MOD32
    while a > 0 and b > 0 do
        local ra = a % 2
        local rb = b % 2
        if ra == 1 and rb == 1 then res = res + bit end
        a = (a - ra) / 2
        b = (b - rb) / 2
        bit = bit * 2
    end
    return res
end

local function bxor(a, b)
    local res, bit = 0, 1
    a = a % MOD32
    b = b % MOD32
    while a > 0 or b > 0 do
        local ra = a % 2
        local rb = b % 2
        if ra ~= rb then res = res + bit end
        a = (a - ra) / 2
        b = (b - rb) / 2
        bit = bit * 2
    end
    return res
end

local function bnot(a)
    return (MOD32 - 1) - (a % MOD32)
end

local function rshift(a, n)
    return math.floor((a % MOD32) / (2 ^ n))
end

local function rrotate(a, n)
    a = a % MOD32
    local p = 2 ^ n
    local lo = a % p
    return math.floor(a / p) + lo * (2 ^ (32 - n))
end

local SHA256_K = {
    0x428a2f98, 0x71374491, 0xb5c0fbcf, 0xe9b5dba5, 0x3956c25b, 0x59f111f1, 0x923f82a4, 0xab1c5ed5,
    0xd807aa98, 0x12835b01, 0x243185be, 0x550c7dc3, 0x72be5d74, 0x80deb1fe, 0x9bdc06a7, 0xc19bf174,
    0xe49b69c1, 0xefbe4786, 0x0fc19dc6, 0x240ca1cc, 0x2de92c6f, 0x4a7484aa, 0x5cb0a9dc, 0x76f988da,
    0x983e5152, 0xa831c66d, 0xb00327c8, 0xbf597fc7, 0xc6e00bf3, 0xd5a79147, 0x06ca6351, 0x14292967,
    0x27b70a85, 0x2e1b2138, 0x4d2c6dfc, 0x53380d13, 0x650a7354, 0x766a0abb, 0x81c2c92e, 0x92722c85,
    0xa2bfe8a1, 0xa81a664b, 0xc24b8b70, 0xc76c51a3, 0xd192e819, 0xd6990624, 0xf40e3585, 0x106aa070,
    0x19a4c116, 0x1e376c08, 0x2748774c, 0x34b0bcb5, 0x391c0cb3, 0x4ed8aa4a, 0x5b9cca4f, 0x682e6ff3,
    0x748f82ee, 0x78a5636f, 0x84c87814, 0x8cc70208, 0x90befffa, 0xa4506ceb, 0xbef9a3f7, 0xc67178f2
}

local function sha256(msg)
    msg = tostring(msg or "")
    local bitlen = #msg * 8
    msg = msg .. "\128"
    while (#msg % 64) ~= 56 do
        msg = msg .. "\0"
    end
    local hi = math.floor(bitlen / MOD32)
    local lo = bitlen % MOD32
    for i = 3, 0, -1 do
        msg = msg .. string.char(math.floor(hi / (2 ^ (i * 8))) % 256)
    end
    for i = 3, 0, -1 do
        msg = msg .. string.char(math.floor(lo / (2 ^ (i * 8))) % 256)
    end

    local H = {
        0x6a09e667, 0xbb67ae85, 0x3c6ef372, 0xa54ff53a,
        0x510e527f, 0x9b05688c, 0x1f83d9ab, 0x5be0cd19
    }

    for blk = 1, #msg, 64 do
        local W = {}
        for i = 1, 16 do
            local off = blk + (i - 1) * 4
            local b1, b2, b3, b4 = msg:byte(off, off + 3)
            W[i] = ((b1 * 256 + b2) * 256 + b3) * 256 + b4
        end
        for i = 17, 64 do
            local w15 = W[i - 15]
            local w2 = W[i - 2]
            local s0 = bxor(bxor(rrotate(w15, 7), rrotate(w15, 18)), rshift(w15, 3))
            local s1 = bxor(bxor(rrotate(w2, 17), rrotate(w2, 19)), rshift(w2, 10))
            W[i] = (W[i - 16] + s0 + W[i - 7] + s1) % MOD32
        end

        local a, b, c, d, e, f, g, h = H[1], H[2], H[3], H[4], H[5], H[6], H[7], H[8]
        for i = 1, 64 do
            local S1 = bxor(bxor(rrotate(e, 6), rrotate(e, 11)), rrotate(e, 25))
            local ch = bxor(band(e, f), band(bnot(e), g))
            local temp1 = (h + S1 + ch + SHA256_K[i] + W[i]) % MOD32
            local S0 = bxor(bxor(rrotate(a, 2), rrotate(a, 13)), rrotate(a, 22))
            local maj = bxor(bxor(band(a, b), band(a, c)), band(b, c))
            local temp2 = (S0 + maj) % MOD32
            h = g
            g = f
            f = e
            e = (d + temp1) % MOD32
            d = c
            c = b
            b = a
            a = (temp1 + temp2) % MOD32
        end

        H[1] = (H[1] + a) % MOD32
        H[2] = (H[2] + b) % MOD32
        H[3] = (H[3] + c) % MOD32
        H[4] = (H[4] + d) % MOD32
        H[5] = (H[5] + e) % MOD32
        H[6] = (H[6] + f) % MOD32
        H[7] = (H[7] + g) % MOD32
        H[8] = (H[8] + h) % MOD32
    end

    local out = {}
    for i = 1, 8 do
        out[i] = string.format("%08x", H[i])
    end
    return table.concat(out)
end

-- ============================================================================
-- Pure Lua JSON Encoder & Decoder
-- ============================================================================
local json = {}

local function escape_str(s)
    s = tostring(s)
    s = s:gsub("\\", "\\\\")
    s = s:gsub('"', '\\"')
    s = s:gsub("\b", "\\b")
    s = s:gsub("\f", "\\f")
    s = s:gsub("\n", "\\n")
    s = s:gsub("\r", "\\r")
    s = s:gsub("\t", "\\t")
    s = s:gsub("[%z\1-\31]", function(c)
        return string.format("\\u%04x", c:byte())
    end)
    return '"' .. s .. '"'
end

local function is_array(t)
    local max = 0
    local count = 0
    for k, _ in pairs(t) do
        if type(k) ~= "number" or k < 1 or math.floor(k) ~= k then
            return false
        end
        if k > max then max = k end
        count = count + 1
    end
    return count > 0 and max == count
end

function json.encode(val)
    local tv = type(val)
    if tv == "nil" then return "null" end
    if tv == "boolean" then return val and "true" or "false" end
    if tv == "number" then
        if val ~= val or val == math.huge or val == -math.huge then return "null" end
        return tostring(val)
    end
    if tv == "string" then return escape_str(val) end
    if tv == "table" then
        if getmetatable(val) == json._array_mt or is_array(val) then
            local parts = {}
            for i = 1, #val do
                parts[i] = json.encode(val[i])
            end
            return "[" .. table.concat(parts, ",") .. "]"
        else
            local parts = {}
            for k, v in pairs(val) do
                parts[#parts + 1] = escape_str(k) .. ":" .. json.encode(v)
            end
            return "{" .. table.concat(parts, ",") .. "}"
        end
    end
    return "null"
end

json._array_mt = {}
function json.array(t)
    return setmetatable(t or {}, json._array_mt)
end

function json.decode(str)
    if type(str) ~= "string" or str:match("^%s*$") then return nil end
    local pos = 1
    local len = #str

    local function skip_ws()
        while pos <= len do
            local c = str:sub(pos, pos)
            if c == " " or c == "\t" or c == "\r" or c == "\n" then
                pos = pos + 1
            else
                break
            end
        end
    end

    local parse_val

    local function parse_str()
        pos = pos + 1 -- skip opening "
        local out = {}
        while pos <= len do
            local c = str:sub(pos, pos)
            if c == '"' then
                pos = pos + 1
                return table.concat(out)
            elseif c == "\\" then
                pos = pos + 1
                local esc = str:sub(pos, pos)
                if esc == '"' or esc == "\\" or esc == "/" then out[#out + 1] = esc
                elseif esc == "b" then out[#out + 1] = "\b"
                elseif esc == "f" then out[#out + 1] = "\f"
                elseif esc == "n" then out[#out + 1] = "\n"
                elseif esc == "r" then out[#out + 1] = "\r"
                elseif esc == "t" then out[#out + 1] = "\t"
                elseif esc == "u" then
                    local hex = str:sub(pos + 1, pos + 4)
                    local cp = tonumber(hex, 16) or 32
                    if cp < 128 then
                        out[#out + 1] = string.char(cp)
                    elseif cp < 2048 then
                        out[#out + 1] = string.char(192 + math.floor(cp / 64), 128 + (cp % 64))
                    else
                        out[#out + 1] = string.char(224 + math.floor(cp / 4096), 128 + (math.floor(cp / 64) % 64), 128 + (cp % 64))
                    end
                    pos = pos + 4
                else
                    out[#out + 1] = esc
                end
                pos = pos + 1
            else
                out[#out + 1] = c
                pos = pos + 1
            end
        end
        error("unterminated string")
    end

    local function parse_num()
        local s = str:match("^-?%d+%.?%d*[eE]?[+-]?%d*", pos)
        pos = pos + #s
        return tonumber(s)
    end

    local function parse_arr()
        pos = pos + 1
        local arr = {}
        skip_ws()
        if str:sub(pos, pos) == "]" then pos = pos + 1 return arr end
        while pos <= len do
            arr[#arr + 1] = parse_val()
            skip_ws()
            local c = str:sub(pos, pos)
            if c == "]" then pos = pos + 1 return arr end
            if c ~= "," then error("expected , or ]") end
            pos = pos + 1
        end
        error("unterminated array")
    end

    local function parse_obj()
        pos = pos + 1
        local obj = {}
        skip_ws()
        if str:sub(pos, pos) == "}" then pos = pos + 1 return obj end
        while pos <= len do
            skip_ws()
            if str:sub(pos, pos) ~= '"' then error("expected string key") end
            local k = parse_str()
            skip_ws()
            if str:sub(pos, pos) ~= ":" then error("expected :") end
            pos = pos + 1
            obj[k] = parse_val()
            skip_ws()
            local c = str:sub(pos, pos)
            if c == "}" then pos = pos + 1 return obj end
            if c ~= "," then error("expected , or }") end
            pos = pos + 1
        end
        error("unterminated object")
    end

    parse_val = function()
        skip_ws()
        local c = str:sub(pos, pos)
        if c == '"' then return parse_str()
        elseif c == "{" then return parse_obj()
        elseif c == "[" then return parse_arr()
        elseif c == "t" and str:sub(pos, pos + 3) == "true" then pos = pos + 4 return true
        elseif c == "f" and str:sub(pos, pos + 4) == "false" then pos = pos + 5 return false
        elseif c == "n" and str:sub(pos, pos + 3) == "null" then pos = pos + 4 return nil
        elseif c == "-" or c:match("%d") then return parse_num()
        end
        error("unexpected json char at " .. pos)
    end

    local ok, res = pcall(parse_val)
    if ok then return res end
    return nil
end

-- ============================================================================
-- Helpers: Random Token, Hex, SQLite3 Safe Driver, Shell Escape
-- ============================================================================
math.randomseed(os.time() + math.floor((os.clock() or 0) * 100000))

local function rand_hex(bytes_len)
    local f = io.open("/dev/urandom", "rb")
    if f then
        local data = f:read(bytes_len)
        f:close()
        if data and #data == bytes_len then
            local t = {}
            for i = 1, #data do
                t[i] = string.format("%02x", data:byte(i))
            end
            return table.concat(t)
        end
    end
    local t = {}
    for i = 1, bytes_len do
        t[i] = string.format("%02x", math.random(0, 255))
    end
    return table.concat(t)
end

local function rand_voucher_code()
    local chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    local f = io.open("/dev/urandom", "rb")
    local raw = f and f:read(6) or nil
    if f then f:close() end
    local out = { "FR-" }
    for i = 1, 6 do
        local idx
        if raw and #raw >= i then
            idx = (raw:byte(i) % #chars) + 1
        else
            idx = math.random(1, #chars)
        end
        out[#out + 1] = chars:sub(idx, idx)
    end
    return table.concat(out)
end

local function hash_password(password, salt)
    salt = salt or rand_hex(8)
    return salt .. ":" .. sha256(salt .. ":" .. tostring(password or ""))
end

local function verify_password(password, stored_hash)
    if not stored_hash or stored_hash == "" then return false end
    local salt, expected = stored_hash:match("^([^:]+):([0-9a-f]+)$")
    if salt and expected then
        return sha256(salt .. ":" .. tostring(password or "")) == expected
    end
    -- Support plain SHA-256 hash inserted by install.sh
    return sha256(tostring(password or "")) == stored_hash:lower()
end

local function sql_str(s)
    if s == nil then return "NULL" end
    s = tostring(s):gsub("%z", "")
    return "'" .. s:gsub("'", "''") .. "'"
end

local function sql_int(v, default)
    local n = tonumber(v)
    if not n then return default or 0 end
    return math.floor(n)
end

local function hex_decode(h)
    if not h or h == "" then return "" end
    return (h:gsub("..", function(cc)
        return string.char(tonumber(cc, 16) or 0)
    end))
end

local function sh_quote(s)
    return "'" .. tostring(s or ""):gsub("'", "'\\''") .. "'"
end

local function sql_exec(sql)
    local tmp = (os.getenv("TMPDIR") or "/tmp") .. "/fr_sql_" .. rand_hex(6) .. ".sql"
    local f = assert(io.open(tmp, "w"))
    f:write("PRAGMA foreign_keys=ON;\n")
    f:write(sql)
    f:close()
    local cmd = "sqlite3 -batch -noheader -cmd '.timeout 5000' -separator '|' " .. sh_quote(DB_PATH) .. " < " .. sh_quote(tmp) .. " 2>&1"
    local p = io.popen(cmd, "r")
    local out = p:read("*a") or ""
    local ok = p:close()
    os.remove(tmp)
    return ok, out
end

local function sql_query(sql, cols)
    local ok, out = sql_exec(sql)
    if not ok then
        return nil, out
    end
    local rows = {}
    for line in out:gmatch("[^\r\n]+") do
        local row = {}
        local idx = 1
        local start = 1
        while true do
            local sep = line:find("|", start, true)
            local val
            if sep then
                val = line:sub(start, sep - 1)
                start = sep + 1
            else
                val = line:sub(start)
            end
            local col = cols[idx]
            if col then
                if col.type == "hex" then
                    row[col.name] = hex_decode(val)
                elseif col.type == "int" then
                    row[col.name] = tonumber(val) or 0
                else
                    row[col.name] = val
                end
            end
            idx = idx + 1
            if not sep then break end
        end
        rows[#rows + 1] = row
    end
    return rows
end

local function run_script(cmd)
    if DRY_RUN then
        return true, "DRY_RUN: " .. cmd
    end
    local p = io.popen(cmd .. " 2>&1", "r")
    local out = p:read("*a") or ""
    local ok = p:close()
    return ok, out
end

local function get_setting(key, default)
    local rows = sql_query("SELECT hex(value) FROM router_settings WHERE key=" .. sql_str(key) .. " LIMIT 1;", {
        { name = "v", type = "hex" }
    })
    if rows and rows[1] then return rows[1].v end
    return default
end

local function set_setting(key, val)
    return sql_exec("INSERT OR REPLACE INTO router_settings (key, value) VALUES (" .. sql_str(key) .. ", " .. sql_str(tostring(val or "")) .. ");")
end

local function get_client_ip()
    return os.getenv("REMOTE_ADDR") or ""
end

local function lookup_mac_by_ip(ip)
    if not ip or ip == "" then return "" end
    local f = io.open(ARP_FILE, "r")
    if not f then return "" end
    for line in f:lines() do
        local aip, _, _, mac = line:match("^(%S+)%s+(%S+)%s+(%S+)%s+(%S+)")
        if aip == ip and mac and mac ~= "00:00:00:00:00:00" then
            f:close()
            return mac:lower()
        end
    end
    f:close()
    return ""
end

local function normalize_mac(mac)
    mac = tostring(mac or ""):lower():gsub("^%s+", ""):gsub("%s+$", "")
    if mac:match("^%x%x:%x%x:%x%x:%x%x:%x%x:%x%x$") then
        return mac
    end
    return ""
end

local function normalize_phone(phone)
    phone = tostring(phone or ""):gsub("[^0-9+]", "")
    if #phone >= 6 and #phone <= 16 then
        return phone
    end
    return ""
end

-- ============================================================================
-- HTTP Request Parsing & Response Helpers
-- ============================================================================
local STATUS_TEXT = {
    [200] = "200 OK",
    [201] = "201 Created",
    [400] = "400 Bad Request",
    [401] = "401 Unauthorized",
    [403] = "403 Forbidden",
    [404] = "404 Not Found",
    [409] = "409 Conflict",
    [500] = "500 Internal Server Error"
}

local function send_json(code, payload)
    local body = json.encode(payload)
    io.write("Status: " .. (STATUS_TEXT[code] or "200 OK") .. "\r\n")
    io.write("Content-Type: application/json; charset=utf-8\r\n")
    io.write("Access-Control-Allow-Origin: *\r\n")
    io.write("Access-Control-Allow-Headers: Authorization, Content-Type\r\n")
    io.write("Access-Control-Allow-Methods: GET, POST, PUT, DELETE, OPTIONS\r\n")
    io.write("Cache-Control: no-store\r\n")
    io.write("\r\n")
    io.write(body)
end

local function send_error(code, msg, extra)
    local res = { ok = false, error = msg }
    if extra then
        for k, v in pairs(extra) do res[k] = v end
    end
    send_json(code, res)
end

local function url_decode(s)
    s = tostring(s or ""):gsub("+", " ")
    return (s:gsub("%%(%x%x)", function(h)
        return string.char(tonumber(h, 16))
    end))
end

local function parse_query(qs)
    local params = {}
    for pair in tostring(qs or ""):gmatch("[^&]+") do
        local k, v = pair:match("^([^=]+)=?(.*)$")
        if k then
            params[url_decode(k)] = url_decode(v)
        end
    end
    return params
end

local function read_body()
    local len = tonumber(os.getenv("CONTENT_LENGTH") or "0") or 0
    if len <= 0 then return "" end
    if len > 1048576 then len = 1048576 end
    return io.read(len) or ""
end

local function get_route()
    local path = os.getenv("PATH_INFO") or ""
    if path == "" then
        local uri = os.getenv("REQUEST_URI") or ""
        path = uri:match("^([^?]+)") or ""
        path = path:gsub("^/api/v1", "")
    else
        path = path:gsub("^/api/v1", "")
    end
    if path == "" then path = "/" end
    return path
end

local function require_admin()
    local auth = os.getenv("HTTP_AUTHORIZATION") or os.getenv("REDIRECT_HTTP_AUTHORIZATION") or ""
    local token = auth:match("^[Bb]earer%s+(.+)$")
    if not token or token == "" then
        send_error(401, "অ্যাডমিন টোকেন প্রয়োজন (Authorization Bearer token missing)")
        return nil
    end
    token = token:gsub("%s+$", "")
    local rows = sql_query(
        "SELECT id, hex(username), hex(role) FROM admins WHERE api_token=" .. sql_str(token) .. " AND is_active=1 LIMIT 1;",
        {
            { name = "id", type = "int" },
            { name = "username", type = "hex" },
            { name = "role", type = "hex" }
        }
    )
    if not rows or not rows[1] then
        send_error(401, "অবৈধ বা মেয়াদোত্তীর্ণ অ্যাডমিন টোকেন")
        return nil
    end
    return rows[1]
end

local function activate_user_session(phone, mac, ip, pkg_id, down_kbps, up_kbps, data_limit_mb, duration_minutes)
    local token = "FR-" .. rand_hex(4):upper()
    -- Expire any previous active sessions for same MAC
    if mac ~= "" then
        sql_exec("UPDATE users SET status='expired' WHERE mac_address=" .. sql_str(mac) .. " AND status='active';")
    end
    local sql = string.format([[
        INSERT INTO users (phone, mac_address, ip_address, session_token, package_id, speed_down_kbps, speed_up_kbps, data_limit_mb, data_used_mb, started_at, expires_at, status)
        VALUES (%s, %s, %s, %s, %d, %d, %d, %d, 0, datetime('now'), datetime('now', '+%d minutes'), 'active');
        SELECT last_insert_rowid();
    ]],
        sql_str(phone), sql_str(mac), sql_str(ip), sql_str(token),
        sql_int(pkg_id), sql_int(down_kbps), sql_int(up_kbps), sql_int(data_limit_mb), sql_int(duration_minutes)
    )
    local rows = sql_query(sql, { { name = "id", type = "int" } })
    local uid = rows and rows[1] and rows[1].id or 0
    if mac ~= "" or ip ~= "" then
        run_script(string.format("%s auth %s %s %d %d",
            sh_quote(TRAFFIC_SH), sh_quote(mac), sh_quote(ip), sql_int(down_kbps), sql_int(up_kbps)))
    end
    return uid, token
end

-- ============================================================================
-- Route Handlers
-- ============================================================================
local method = (os.getenv("REQUEST_METHOD") or "GET"):upper()
local route = get_route()
local query = parse_query(os.getenv("QUERY_STRING") or "")

if method == "OPTIONS" then
    send_json(200, { ok = true })
    os.exit(0)
end

local body_data = nil
local function get_json_body()
    if body_data ~= nil then return body_data end
    local raw = read_body()
    body_data = json.decode(raw) or {}
    return body_data
end

-- 1. GET /portal/info
if method == "GET" and route == "/portal/info" then
    local client_ip = get_client_ip()
    local client_mac = normalize_mac(query.mac)
    if client_mac == "" then
        client_mac = lookup_mac_by_ip(client_ip)
    end
    local pkgs = sql_query([[
        SELECT id, hex(name), duration_minutes, speed_down_kbps, speed_up_kbps, data_limit_mb, price_bdt
        FROM packages WHERE is_active=1 ORDER BY price_bdt ASC, id ASC;
    ]], {
        { name = "id", type = "int" },
        { name = "name", type = "hex" },
        { name = "duration_minutes", type = "int" },
        { name = "speed_down_kbps", type = "int" },
        { name = "speed_up_kbps", type = "int" },
        { name = "data_limit_mb", type = "int" },
        { name = "price_bdt", type = "int" }
    }) or {}

    send_json(200, {
        ok = true,
        brand_name = get_setting("brand_name", "FR Router Setup"),
        brand_name_bn = get_setting("brand_name_bn", "এফ আর রাউটার সেটআপ"),
        router_name = get_setting("router_name", "FR Router - Main"),
        bkash_no = get_setting("bkash_no", ""),
        nagad_no = get_setting("nagad_no", ""),
        portal_notice = get_setting("portal_notice", ""),
        client_ip = client_ip,
        client_mac = client_mac,
        packages = json.array(pkgs)
    })

-- 2. POST /portal/payment-request
elseif method == "POST" and route == "/portal/payment-request" then
    local b = get_json_body()
    local phone = normalize_phone(b.phone)
    local mac = normalize_mac(b.mac_address or b.mac)
    local ip = get_client_ip()
    if mac == "" then mac = lookup_mac_by_ip(ip) end
    if mac == "" then mac = "ip:" .. (ip ~= "" and ip or "unknown") end

    local pkg_id = sql_int(b.package_id, 0)
    local pay_method = tostring(b.method or ""):lower()
    local trx_id = tostring(b.trx_id or ""):gsub("^%s+", ""):gsub("%s+$", ""):upper()

    if phone == "" then
        return send_error(400, "সঠিক মোবাইল নম্বর দিন")
    end
    if pay_method ~= "bkash" and pay_method ~= "nagad" then
        return send_error(400, "পেমেন্ট মেথড অবশ্যই bKash বা Nagad হতে হবে")
    end
    if #trx_id < 5 or #trx_id > 40 or not trx_id:match("^[A-Z0-9_-]+$") then
        return send_error(400, "সঠিক Transaction ID (TrxID) লিখুন")
    end

    local pkgs = sql_query("SELECT id FROM packages WHERE id=" .. pkg_id .. " AND is_active=1 LIMIT 1;", {
        { name = "id", type = "int" }
    })
    if not pkgs or not pkgs[1] then
        return send_error(400, "নির্বাচিত প্যাকেজটি পাওয়া যায়নি")
    end

    -- Duplicate TrxID Check
    local dup = sql_query("SELECT id, status FROM payment_requests WHERE trx_id=" .. sql_str(trx_id) .. " LIMIT 1;", {
        { name = "id", type = "int" },
        { name = "status", type = "text" }
    })
    if dup and dup[1] then
        return send_error(409, "সতর্কতা: এই Transaction ID (" .. trx_id .. ") ইতোমধ্যে ব্যবহৃত হয়েছে!", { duplicate = true })
    end

    local ok, err = sql_exec(string.format([[
        INSERT INTO payment_requests (phone, mac_address, package_id, method, trx_id, status)
        VALUES (%s, %s, %d, %s, %s, 'pending');
    ]], sql_str(phone), sql_str(mac), pkg_id, sql_str(pay_method), sql_str(trx_id)))

    if not ok then
        if tostring(err):lower():find("unique") then
            return send_error(409, "সতর্কতা: ডুপ্লিকেট Transaction ID গ্রহণযোগ্য নয়!", { duplicate = true })
        end
        return send_error(500, "ডাটাবেস ত্রুটি: " .. tostring(err))
    end

    send_json(201, {
        ok = true,
        status = "pending",
        mac_address = mac,
        trx_id = trx_id,
        message = "আপনার পেমেন্ট অনুমোদনের অপেক্ষায় আছে"
    })

-- 3. GET /portal/status
elseif method == "GET" and route == "/portal/status" then
    local token = tostring(query.token or ""):gsub("%s+", "")
    local mac = normalize_mac(query.mac)
    local phone = normalize_phone(query.phone)
    local ip = get_client_ip()
    if mac == "" and ip ~= "" then
        mac = lookup_mac_by_ip(ip)
    end

    local user_rows = nil
    local user_cols = {
        { name = "id", type = "int" },
        { name = "phone", type = "hex" },
        { name = "mac_address", type = "hex" },
        { name = "session_token", type = "hex" },
        { name = "package_name", type = "hex" },
        { name = "speed_down_kbps", type = "int" },
        { name = "speed_up_kbps", type = "int" },
        { name = "data_limit_mb", type = "int" },
        { name = "data_used_mb", type = "int" },
        { name = "started_at", type = "text" },
        { name = "expires_at", type = "text" },
        { name = "status", type = "text" },
        { name = "remaining_seconds", type = "int" }
    }

    local base_sel = [[
        SELECT u.id, hex(u.phone), hex(u.mac_address), hex(u.session_token), hex(p.name),
               u.speed_down_kbps, u.speed_up_kbps, u.data_limit_mb, u.data_used_mb,
               u.started_at, u.expires_at, u.status,
               CAST(MAX(0, (julianday(u.expires_at) - julianday('now')) * 86400) AS INTEGER)
        FROM users u
        LEFT JOIN packages p ON p.id = u.package_id
    ]]

    if token ~= "" then
        user_rows = sql_query(base_sel .. " WHERE u.session_token=" .. sql_str(token) .. " ORDER BY u.id DESC LIMIT 1;", user_cols)
    elseif mac ~= "" then
        user_rows = sql_query(base_sel .. " WHERE u.mac_address=" .. sql_str(mac) .. " ORDER BY u.id DESC LIMIT 1;", user_cols)
    elseif phone ~= "" then
        user_rows = sql_query(base_sel .. " WHERE u.phone=" .. sql_str(phone) .. " ORDER BY u.id DESC LIMIT 1;", user_cols)
    end

    local u = user_rows and user_rows[1] or nil
    if u and u.status == "active" and u.remaining_seconds > 0 then
        local rem_mb = u.data_limit_mb > 0 and math.max(0, u.data_limit_mb - u.data_used_mb) or -1
        return send_json(200, {
            ok = true,
            state = "active",
            user = u,
            remaining_seconds = u.remaining_seconds,
            remaining_mb = rem_mb
        })
    end

    -- Check latest payment request
    local req_rows = nil
    if mac ~= "" or phone ~= "" then
        local cond = mac ~= "" and ("mac_address=" .. sql_str(mac)) or ("phone=" .. sql_str(phone))
        req_rows = sql_query(
            "SELECT id, hex(trx_id), status, created_at FROM payment_requests WHERE " .. cond .. " ORDER BY id DESC LIMIT 1;",
            {
                { name = "id", type = "int" },
                { name = "trx_id", type = "hex" },
                { name = "status", type = "text" },
                { name = "created_at", type = "text" }
            }
        )
    end

    local r = req_rows and req_rows[1] or nil
    if r and r.status == "pending" then
        return send_json(200, { ok = true, state = "pending", request = r })
    elseif r and r.status == "rejected" then
        return send_json(200, { ok = true, state = "rejected", request = r })
    elseif u then
        return send_json(200, { ok = true, state = u.status, user = u, remaining_seconds = 0, remaining_mb = 0 })
    end

    send_json(200, { ok = true, state = "none" })

-- 4. POST /portal/voucher-activate
elseif method == "POST" and route == "/portal/voucher-activate" then
    local b = get_json_body()
    local code = tostring(b.code or ""):gsub("%s+", ""):upper()
    local phone = normalize_phone(b.phone)
    if phone == "" then phone = "voucher" end
    local mac = normalize_mac(b.mac_address or b.mac)
    local ip = get_client_ip()
    if mac == "" then mac = lookup_mac_by_ip(ip) end
    if mac == "" then mac = "ip:" .. (ip ~= "" and ip or "voucher") end

    if code == "" then
        return send_error(400, "ভাউচার কোড লিখুন")
    end

    local vrows = sql_query([[
        SELECT v.id, v.package_id, v.is_used, p.duration_minutes, p.speed_down_kbps, p.speed_up_kbps, p.data_limit_mb, hex(p.name)
        FROM vouchers v
        JOIN packages p ON p.id = v.package_id
        WHERE v.code=]] .. sql_str(code) .. [[ LIMIT 1;
    ]], {
        { name = "id", type = "int" },
        { name = "package_id", type = "int" },
        { name = "is_used", type = "int" },
        { name = "duration_minutes", type = "int" },
        { name = "speed_down_kbps", type = "int" },
        { name = "speed_up_kbps", type = "int" },
        { name = "data_limit_mb", type = "int" },
        { name = "package_name", type = "hex" }
    })

    local v = vrows and vrows[1] or nil
    if not v then
        return send_error(404, "ভুল ভাউচার কোড! আবার যাচাই করুন।")
    end
    if v.is_used == 1 then
        return send_error(409, "এই ভাউচার কোডটি ইতোমধ্যে ব্যবহৃত হয়েছে!")
    end

    sql_exec(string.format(
        "UPDATE vouchers SET is_used=1, used_by_mac=%s, used_at=datetime('now') WHERE id=%d;",
        sql_str(mac), v.id
    ))
    local uid, token = activate_user_session(phone, mac, ip, v.package_id, v.speed_down_kbps, v.speed_up_kbps, v.data_limit_mb, v.duration_minutes)

    send_json(200, {
        ok = true,
        state = "active",
        user_id = uid,
        session_token = token,
        package_name = v.package_name,
        message = "ভাউচার সক্রিয় হয়েছে! ইন্টারনেট চালু।"
    })

-- 5. POST /portal/reconnect (MAC Randomization Recovery)
elseif method == "POST" and route == "/portal/reconnect" then
    local b = get_json_body()
    local phone = normalize_phone(b.phone)
    local pin = tostring(b.token or b.session_token or b.pin or ""):gsub("%s+", ""):upper()
    local new_mac = normalize_mac(b.mac_address or b.mac)
    local ip = get_client_ip()
    if new_mac == "" then new_mac = lookup_mac_by_ip(ip) end

    if pin == "" then
        return send_error(400, "Session PIN বা ভাউচার কোড দিন")
    end

    local urows = sql_query([[
        SELECT id, hex(phone), hex(mac_address), hex(session_token), speed_down_kbps, speed_up_kbps, status,
               CAST((julianday(expires_at) - julianday('now')) * 86400 AS INTEGER)
        FROM users
        WHERE UPPER(session_token)=]] .. sql_str(pin) .. [[
          AND (phone=]] .. sql_str(phone) .. [[ OR ]] .. sql_str(phone) .. [[='')
        ORDER BY id DESC LIMIT 1;
    ]], {
        { name = "id", type = "int" },
        { name = "phone", type = "hex" },
        { name = "mac_address", type = "hex" },
        { name = "session_token", type = "hex" },
        { name = "speed_down_kbps", type = "int" },
        { name = "speed_up_kbps", type = "int" },
        { name = "status", type = "text" },
        { name = "rem_sec", type = "int" }
    })

    local u = urows and urows[1] or nil
    if not u then
        return send_error(404, "সেশন খুঁজে পাওয়া যায়নি! সঠিক মোবাইল নম্বর ও PIN দিন।")
    end
    if u.status == "blocked" then
        return send_error(403, "এই অ্যাকাউন্টটি অ্যাডমিন কর্তৃক ব্লক করা হয়েছে।")
    end
    if u.status ~= "active" or u.rem_sec <= 0 then
        return send_error(403, "আপনার প্যাকেজের মেয়াদ শেষ হয়ে গেছে।")
    end

    if new_mac ~= "" then
        sql_exec("UPDATE users SET mac_address=" .. sql_str(new_mac) .. ", ip_address=" .. sql_str(ip) .. " WHERE id=" .. u.id .. ";")
        run_script(string.format("%s auth %s %s %d %d",
            sh_quote(TRAFFIC_SH), sh_quote(new_mac), sh_quote(ip), u.speed_down_kbps, u.speed_up_kbps))
    end

    send_json(200, {
        ok = true,
        state = "active",
        session_token = u.session_token,
        mac_address = new_mac,
        remaining_seconds = u.rem_sec,
        message = "ডিভাইস পুনরায় সংযুক্ত হয়েছে!"
    })

-- 6. GET /portal/download-app
elseif method == "GET" and route == "/portal/download-app" then
    local f = io.open(APK_PATH, "rb")
    if not f then
        return send_error(404, "User App APK এখনো রাউটারে আপলোড করা হয়নি।")
    end
    local data = f:read("*a")
    f:close()
    io.write("Status: 200 OK\r\n")
    io.write("Content-Type: application/vnd.android.package-archive\r\n")
    io.write("Content-Disposition: attachment; filename=\"FR-Router-Setup-User.apk\"\r\n")
    io.write("Content-Length: " .. #data .. "\r\n\r\n")
    io.write(data)

-- 7. POST /admin/login
elseif method == "POST" and route == "/admin/login" then
    local b = get_json_body()
    local username = tostring(b.username or ""):gsub("%s+", "")
    local password = tostring(b.password or "")

    local rows = sql_query(
        "SELECT id, hex(username), hex(password_hash), hex(role), hex(api_token), is_active FROM admins WHERE username=" .. sql_str(username) .. " LIMIT 1;",
        {
            { name = "id", type = "int" },
            { name = "username", type = "hex" },
            { name = "password_hash", type = "hex" },
            { name = "role", type = "hex" },
            { name = "api_token", type = "hex" },
            { name = "is_active", type = "int" }
        }
    )
    local a = rows and rows[1] or nil
    if not a or a.is_active ~= 1 or not verify_password(password, a.password_hash) then
        return send_error(401, "ইউজারনেম বা পাসওয়ার্ড সঠিক নয়")
    end

    send_json(200, {
        ok = true,
        token = a.api_token,
        admin = { id = a.id, username = a.username, role = a.role }
    })

-- ============================================================================
-- Protected Admin Endpoints
-- ============================================================================
elseif route:sub(1, 7) == "/admin/" then
    local admin = require_admin()
    if not admin then return end

    -- GET /admin/health
    if method == "GET" and route == "/admin/health" then
        local mem_total, mem_avail = 0, 0
        local mf = io.open("/proc/meminfo", "r")
        if mf then
            for line in mf:lines() do
                local kt = line:match("^MemTotal:%s+(%d+)")
                local ka = line:match("^MemAvailable:%s+(%d+)") or line:match("^MemFree:%s+(%d+)")
                if kt then mem_total = tonumber(kt) end
                if ka and (line:match("^MemAvailable:") or mem_avail == 0) then mem_avail = tonumber(ka) end
            end
            mf:close()
        end

        local load1 = "0.00"
        local lf = io.open("/proc/loadavg", "r")
        if lf then
            load1 = lf:read("*l"):match("^(%S+)") or "0.00"
            lf:close()
        end

        local flash_total_kb, flash_used_kb, flash_pct = 0, 0, 0
        local dfp = io.popen("df -k /overlay 2>/dev/null || df -k / 2>/dev/null", "r")
        if dfp then
            local _ = dfp:read("*l")
            local line = dfp:read("*l") or ""
            dfp:close()
            local _, sz, used, _, pct = line:match("^(%S+)%s+(%d+)%s+(%d+)%s+(%d+)%s+(%d+)%%")
            if sz then
                flash_total_kb = tonumber(sz) or 0
                flash_used_kb = tonumber(used) or 0
                flash_pct = tonumber(pct) or 0
            end
        end

        local counts = sql_query([[
            SELECT
                (SELECT COUNT(*) FROM users WHERE status='active'),
                (SELECT COUNT(*) FROM payment_requests WHERE status='pending'),
                (SELECT COUNT(*) FROM admins WHERE is_active=1);
        ]], {
            { name = "active_users", type = "int" },
            { name = "pending_requests", type = "int" },
            { name = "admin_count", type = "int" }
        })
        local c = counts and counts[1] or { active_users = 0, pending_requests = 0, admin_count = 0 }

        send_json(200, {
            ok = true,
            online = true,
            brand_name = get_setting("brand_name", "FR Router Setup"),
            router_name = get_setting("router_name", "FR Router - Main"),
            cpu_load = load1,
            ram_total_kb = mem_total,
            ram_free_kb = mem_avail,
            flash_total_kb = flash_total_kb,
            flash_used_kb = flash_used_kb,
            flash_used_pct = flash_pct,
            flash_warning = flash_pct >= 90,
            active_users = c.active_users,
            pending_requests = c.pending_requests,
            admin_count = c.admin_count,
            wg_role = get_setting("wg_role", "none"),
            wg_ip = get_setting("wg_ip", "")
        })

    -- GET /admin/admins
    elseif method == "GET" and route == "/admin/admins" then
        local rows = sql_query(
            "SELECT id, hex(username), hex(role), hex(api_token), is_active, created_at FROM admins ORDER BY id ASC;",
            {
                { name = "id", type = "int" },
                { name = "username", type = "hex" },
                { name = "role", type = "hex" },
                { name = "api_token", type = "hex" },
                { name = "is_active", type = "int" },
                { name = "created_at", type = "text" }
            }
        ) or {}
        send_json(200, { ok = true, admins = json.array(rows) })

    -- POST /admin/admins (Unlimited Admins)
    elseif method == "POST" and route == "/admin/admins" then
        local b = get_json_body()
        local uname = tostring(b.username or ""):gsub("%s+", "")
        local pass = tostring(b.password or "")
        local role = tostring(b.role or "manager")
        if role ~= "super_admin" and role ~= "manager" then role = "manager" end
        if #uname < 3 or not uname:match("^[A-Za-z0-9._-]+$") then
            return send_error(400, "অবৈধ অ্যাডমিন ইউজারনেম")
        end
        if #pass < 4 then
            return send_error(400, "পাসওয়ার্ড কমপক্ষে ৪ অক্ষরের হতে হবে")
        end
        local tok = "adm_" .. rand_hex(24)
        local phash = hash_password(pass)
        local ok, err = sql_exec(string.format(
            "INSERT INTO admins (username, password_hash, role, api_token, is_active) VALUES (%s, %s, %s, %s, 1);",
            sql_str(uname), sql_str(phash), sql_str(role), sql_str(tok)
        ))
        if not ok then
            return send_error(409, "ইউজারনেমটি আগে থেকেই আছে বা ডাটাবেস ত্রুটি: " .. tostring(err))
        end
        send_json(201, { ok = true, username = uname, role = role, api_token = tok })

    -- DELETE /admin/admins/{id}
    elseif method == "DELETE" and route:match("^/admin/admins/(%d+)$") then
        local target_id = tonumber(route:match("^/admin/admins/(%d+)$"))
        if target_id == admin.id then
            return send_error(400, "নিজের অ্যাডমিন অ্যাকাউন্ট নিজে মুছতে পারবেন না")
        end
        sql_exec("DELETE FROM admins WHERE id=" .. target_id .. ";")
        send_json(200, { ok = true })

    -- GET /admin/requests
    elseif method == "GET" and route == "/admin/requests" then
        local st = tostring(query.status or "pending")
        local where = ""
        if st == "pending" or st == "approved" or st == "rejected" then
            where = "WHERE pr.status=" .. sql_str(st)
        end
        local rows = sql_query([[
            SELECT pr.id, hex(pr.phone), hex(pr.mac_address), pr.package_id, hex(p.name), p.price_bdt,
                   hex(pr.method), hex(pr.trx_id), hex(pr.status), pr.created_at
            FROM payment_requests pr
            JOIN packages p ON p.id = pr.package_id
        ]] .. where .. " ORDER BY pr.id DESC LIMIT 200;", {
            { name = "id", type = "int" },
            { name = "phone", type = "hex" },
            { name = "mac_address", type = "hex" },
            { name = "package_id", type = "int" },
            { name = "package_name", type = "hex" },
            { name = "price_bdt", type = "int" },
            { name = "method", type = "hex" },
            { name = "trx_id", type = "hex" },
            { name = "status", type = "hex" },
            { name = "created_at", type = "text" }
        }) or {}
        send_json(200, { ok = true, requests = json.array(rows) })

    -- POST /admin/requests/{id}/approve
    elseif method == "POST" and route:match("^/admin/requests/(%d+)/approve$") then
        local rid = tonumber(route:match("^/admin/requests/(%d+)/approve$"))
        local rows = sql_query([[
            SELECT pr.id, hex(pr.phone), hex(pr.mac_address), pr.package_id, hex(pr.status),
                   p.duration_minutes, p.speed_down_kbps, p.speed_up_kbps, p.data_limit_mb
            FROM payment_requests pr
            JOIN packages p ON p.id = pr.package_id
            WHERE pr.id=]] .. rid .. [[ LIMIT 1;
        ]], {
            { name = "id", type = "int" },
            { name = "phone", type = "hex" },
            { name = "mac_address", type = "hex" },
            { name = "package_id", type = "int" },
            { name = "status", type = "hex" },
            { name = "duration_minutes", type = "int" },
            { name = "speed_down_kbps", type = "int" },
            { name = "speed_up_kbps", type = "int" },
            { name = "data_limit_mb", type = "int" }
        })
        local r = rows and rows[1] or nil
        if not r then return send_error(404, "রিকোয়েস্ট পাওয়া যায়নি") end
        if r.status ~= "pending" then return send_error(409, "এই রিকোয়েস্টটি ইতোমধ্যে " .. r.status .. " অবস্থায় আছে") end

        local ip = ""
        local mac = normalize_mac(r.mac_address)
        if mac == "" and r.mac_address:match("^ip:") then
            ip = r.mac_address:sub(4)
        end

        sql_exec(string.format(
            "UPDATE payment_requests SET status='approved', approved_by_admin_id=%d, updated_at=datetime('now') WHERE id=%d;",
            admin.id, rid
        ))
        local uid, token = activate_user_session(r.phone, mac ~= "" and mac or r.mac_address, ip, r.package_id, r.speed_down_kbps, r.speed_up_kbps, r.data_limit_mb, r.duration_minutes)

        send_json(200, {
            ok = true,
            user_id = uid,
            session_token = token,
            message = "পেমেন্ট অনুমোদিত এবং ইউজার ইন্টারনেট চালু হয়েছে"
        })

    -- POST /admin/requests/{id}/reject
    elseif method == "POST" and route:match("^/admin/requests/(%d+)/reject$") then
        local rid = tonumber(route:match("^/admin/requests/(%d+)/reject$"))
        sql_exec(string.format(
            "UPDATE payment_requests SET status='rejected', approved_by_admin_id=%d, updated_at=datetime('now') WHERE id=%d AND status='pending';",
            admin.id, rid
        ))
        send_json(200, { ok = true, message = "পেমেন্ট রিকোয়েস্ট বাতিল করা হয়েছে" })

    -- GET /admin/users
    elseif method == "GET" and route == "/admin/users" then
        local rows = sql_query([[
            SELECT u.id, hex(u.phone), hex(u.mac_address), hex(u.ip_address), hex(u.session_token),
                   u.package_id, hex(p.name), u.speed_down_kbps, u.speed_up_kbps,
                   u.data_limit_mb, u.data_used_mb, u.started_at, u.expires_at, hex(u.status),
                   CAST(MAX(0, (julianday(u.expires_at) - julianday('now')) * 86400) AS INTEGER)
            FROM users u
            LEFT JOIN packages p ON p.id = u.package_id
            ORDER BY u.id DESC LIMIT 300;
        ]], {
            { name = "id", type = "int" },
            { name = "phone", type = "hex" },
            { name = "mac_address", type = "hex" },
            { name = "ip_address", type = "hex" },
            { name = "session_token", type = "hex" },
            { name = "package_id", type = "int" },
            { name = "package_name", type = "hex" },
            { name = "speed_down_kbps", type = "int" },
            { name = "speed_up_kbps", type = "int" },
            { name = "data_limit_mb", type = "int" },
            { name = "data_used_mb", type = "int" },
            { name = "started_at", type = "text" },
            { name = "expires_at", type = "text" },
            { name = "status", type = "hex" },
            { name = "remaining_seconds", type = "int" }
        }) or {}
        send_json(200, { ok = true, users = json.array(rows) })

    -- POST /admin/users/{id}/control
    elseif method == "POST" and route:match("^/admin/users/(%d+)/control$") then
        local uid = tonumber(route:match("^/admin/users/(%d+)/control$"))
        local b = get_json_body()
        local rows = sql_query("SELECT id, hex(mac_address), hex(ip_address), speed_down_kbps, speed_up_kbps, data_limit_mb, hex(status) FROM users WHERE id=" .. uid .. " LIMIT 1;", {
            { name = "id", type = "int" },
            { name = "mac_address", type = "hex" },
            { name = "ip_address", type = "hex" },
            { name = "speed_down_kbps", type = "int" },
            { name = "speed_up_kbps", type = "int" },
            { name = "data_limit_mb", type = "int" },
            { name = "status", type = "hex" }
        })
        local u = rows and rows[1] or nil
        if not u then return send_error(404, "ইউজার পাওয়া যায়নি") end

        local action = tostring(b.action or "update")
        local down = b.speed_down_kbps and sql_int(b.speed_down_kbps, u.speed_down_kbps) or u.speed_down_kbps
        local up = b.speed_up_kbps and sql_int(b.speed_up_kbps, u.speed_up_kbps) or u.speed_up_kbps
        local dlim = b.data_limit_mb and sql_int(b.data_limit_mb, u.data_limit_mb) or u.data_limit_mb
        local add_min = sql_int(b.add_minutes, 0)

        local new_status = u.status
        if action == "block" then new_status = "blocked"
        elseif action == "unblock" then new_status = "active"
        elseif action == "expire" then new_status = "expired"
        end

        local exp_sql = add_min ~= 0 and string.format(", expires_at = datetime(expires_at, '%+d minutes')", add_min) or ""
        sql_exec(string.format(
            "UPDATE users SET speed_down_kbps=%d, speed_up_kbps=%d, data_limit_mb=%d, status=%s %s WHERE id=%d;",
            down, up, dlim, sql_str(new_status), exp_sql, uid
        ))

        if new_status == "blocked" then
            run_script(string.format("%s block %s %s", sh_quote(TRAFFIC_SH), sh_quote(u.mac_address), sh_quote(u.ip_address)))
        elseif new_status == "expired" then
            run_script(string.format("%s deauth %s %s", sh_quote(TRAFFIC_SH), sh_quote(u.mac_address), sh_quote(u.ip_address)))
        elseif new_status == "active" then
            run_script(string.format("%s auth %s %s %d %d", sh_quote(TRAFFIC_SH), sh_quote(u.mac_address), sh_quote(u.ip_address), down, up))
        end

        send_json(200, { ok = true, status = new_status })

    -- POST /admin/vouchers/generate
    elseif method == "POST" and route == "/admin/vouchers/generate" then
        local b = get_json_body()
        local pkg_id = sql_int(b.package_id, 0)
        local count = math.min(500, math.max(1, sql_int(b.count, 10)))

        local pkgs = sql_query("SELECT id, hex(name) FROM packages WHERE id=" .. pkg_id .. " LIMIT 1;", {
            { name = "id", type = "int" },
            { name = "name", type = "hex" }
        })
        if not pkgs or not pkgs[1] then return send_error(400, "প্যাকেজ পাওয়া যায়নি") end

        local codes = {}
        local sql_parts = { "BEGIN;" }
        for _ = 1, count do
            local code = rand_voucher_code()
            codes[#codes + 1] = code
            sql_parts[#sql_parts + 1] = string.format(
                "INSERT OR IGNORE INTO vouchers (code, package_id, is_used, created_by_admin_id) VALUES (%s, %d, 0, %d);",
                sql_str(code), pkg_id, admin.id
            )
        end
        sql_parts[#sql_parts + 1] = "COMMIT;"
        sql_exec(table.concat(sql_parts, "\n"))

        send_json(201, { ok = true, package_name = pkgs[1].name, count = #codes, codes = json.array(codes) })

    -- GET /admin/vouchers
    elseif method == "GET" and route == "/admin/vouchers" then
        local rows = sql_query([[
            SELECT v.id, hex(v.code), v.package_id, hex(p.name), p.price_bdt, v.is_used, hex(COALESCE(v.used_by_mac,'')), v.created_at, COALESCE(v.used_at,'')
            FROM vouchers v
            JOIN packages p ON p.id = v.package_id
            ORDER BY v.id DESC LIMIT 500;
        ]], {
            { name = "id", type = "int" },
            { name = "code", type = "hex" },
            { name = "package_id", type = "int" },
            { name = "package_name", type = "hex" },
            { name = "price_bdt", type = "int" },
            { name = "is_used", type = "int" },
            { name = "used_by_mac", type = "hex" },
            { name = "created_at", type = "text" },
            { name = "used_at", type = "text" }
        }) or {}
        send_json(200, { ok = true, vouchers = json.array(rows) })

    -- GET /admin/packages
    elseif method == "GET" and route == "/admin/packages" then
        local rows = sql_query(
            "SELECT id, hex(name), duration_minutes, speed_down_kbps, speed_up_kbps, data_limit_mb, price_bdt, is_active FROM packages WHERE is_active=1 ORDER BY duration_minutes ASC, price_bdt ASC, id ASC;",
            {
                { name = "id", type = "int" },
                { name = "name", type = "hex" },
                { name = "duration_minutes", type = "int" },
                { name = "speed_down_kbps", type = "int" },
                { name = "speed_up_kbps", type = "int" },
                { name = "data_limit_mb", type = "int" },
                { name = "price_bdt", type = "int" },
                { name = "is_active", type = "int" }
            }
        ) or {}
        send_json(200, { ok = true, packages = json.array(rows) })

    -- POST /admin/packages
    elseif method == "POST" and route == "/admin/packages" then
        local b = get_json_body()
        local name = tostring(b.name or ""):gsub("^%s+", ""):gsub("%s+$", "")
        if name == "" then return send_error(400, "প্যাকেজের নাম দিন") end
        sql_exec(string.format([[
            INSERT INTO packages (name, duration_minutes, speed_down_kbps, speed_up_kbps, data_limit_mb, price_bdt, is_active)
            VALUES (%s, %d, %d, %d, %d, %d, %d);
        ]], sql_str(name), sql_int(b.duration_minutes, 1440), sql_int(b.speed_down_kbps, 5120), sql_int(b.speed_up_kbps, 2048), sql_int(b.data_limit_mb, 0), sql_int(b.price_bdt, 20), sql_int(b.is_active, 1)))
        send_json(201, { ok = true })

    -- PUT /admin/packages/{id}
    elseif method == "PUT" and route:match("^/admin/packages/(%d+)$") then
        local pid = tonumber(route:match("^/admin/packages/(%d+)$"))
        local b = get_json_body()
        local name = tostring(b.name or ""):gsub("^%s+", ""):gsub("%s+$", "")
        if name == "" then return send_error(400, "প্যাকেজের নাম দিন") end
        sql_exec(string.format([[
            UPDATE packages SET name=%s, duration_minutes=%d, speed_down_kbps=%d, speed_up_kbps=%d, data_limit_mb=%d, price_bdt=%d, is_active=%d
            WHERE id=%d;
        ]], sql_str(name), sql_int(b.duration_minutes, 1440), sql_int(b.speed_down_kbps, 5120), sql_int(b.speed_up_kbps, 2048), sql_int(b.data_limit_mb, 0), sql_int(b.price_bdt, 20), sql_int(b.is_active, 1), pid))
        send_json(200, { ok = true })

    -- DELETE /admin/packages/{id}
    elseif method == "DELETE" and route:match("^/admin/packages/(%d+)$") then
        local pid = tonumber(route:match("^/admin/packages/(%d+)$"))
        local refs = sql_query(string.format([[
            SELECT (
                (SELECT COUNT(*) FROM users WHERE package_id=%d) +
                (SELECT COUNT(*) FROM payment_requests WHERE package_id=%d) +
                (SELECT COUNT(*) FROM vouchers WHERE package_id=%d)
            );
        ]], pid, pid, pid), { { name = "cnt", type = "int" } })
        local cnt = refs and refs[1] and refs[1].cnt or 0
        if cnt > 0 then
            sql_exec("UPDATE packages SET is_active=0 WHERE id=" .. pid .. ";")
        else
            sql_exec("DELETE FROM packages WHERE id=" .. pid .. ";")
        end
        send_json(200, { ok = true, message = "প্যাকেজ মুছে ফেলা হয়েছে" })

    -- GET /admin/config/export (Automation 2: Backup & Clone)
    elseif method == "GET" and route == "/admin/config/export" then
        local pkgs = sql_query(
            "SELECT hex(name), duration_minutes, speed_down_kbps, speed_up_kbps, data_limit_mb, price_bdt, is_active FROM packages WHERE is_active=1 ORDER BY id ASC;",
            {
                { name = "name", type = "hex" },
                { name = "duration_minutes", type = "int" },
                { name = "speed_down_kbps", type = "int" },
                { name = "speed_up_kbps", type = "int" },
                { name = "data_limit_mb", type = "int" },
                { name = "price_bdt", type = "int" },
                { name = "is_active", type = "int" }
            }
        ) or {}
        local settings = {
            bkash_no = get_setting("bkash_no", ""),
            nagad_no = get_setting("nagad_no", ""),
            portal_notice = get_setting("portal_notice", ""),
            wifi_ssid = get_setting("wifi_ssid", "FR Router Setup")
        }
        send_json(200, {
            ok = true,
            brand = "FR Router Setup",
            exported_at = os.date("!%Y-%m-%dT%H:%M:%SZ"),
            settings = settings,
            packages = json.array(pkgs)
        })

    -- POST /admin/config/import (Automation 2: 1-Click Clone)
    elseif method == "POST" and route == "/admin/config/import" then
        local b = get_json_body()
        if type(b.settings) == "table" then
            for _, k in ipairs({ "bkash_no", "nagad_no", "portal_notice", "wifi_ssid" }) do
                if b.settings[k] ~= nil then set_setting(k, b.settings[k]) end
            end
        end
        if type(b.packages) == "table" and #b.packages > 0 then
            local parts = { "BEGIN;", "UPDATE packages SET is_active=0;" }
            for _, p in ipairs(b.packages) do
                if type(p) == "table" and p.name then
                    parts[#parts + 1] = string.format([[
                        INSERT INTO packages (name, duration_minutes, speed_down_kbps, speed_up_kbps, data_limit_mb, price_bdt, is_active)
                        VALUES (%s, %d, %d, %d, %d, %d, %d);
                    ]], sql_str(p.name), sql_int(p.duration_minutes, 1440), sql_int(p.speed_down_kbps, 5120), sql_int(p.speed_up_kbps, 2048), sql_int(p.data_limit_mb, 0), sql_int(p.price_bdt, 20), sql_int(p.is_active, 1))
                end
            end
            parts[#parts + 1] = "COMMIT;"
            sql_exec(table.concat(parts, "\n"))
        end
        send_json(200, { ok = true, message = "সেটিংস ও প্যাকেজ সফলভাবে ক্লোন হয়েছে!" })

    -- POST /admin/settings/billing
    elseif method == "POST" and route == "/admin/settings/billing" then
        local b = get_json_body()
        if b.router_name then set_setting("router_name", b.router_name) end
        if b.bkash_no then set_setting("bkash_no", b.bkash_no) end
        if b.nagad_no then set_setting("nagad_no", b.nagad_no) end
        if b.portal_notice then set_setting("portal_notice", b.portal_notice) end
        send_json(200, { ok = true, message = "বিলিং সেটিংস সেভ হয়েছে" })

    -- POST /admin/settings/network (Automation 4: PPPoE/DHCP/WiFi UCI)
    elseif method == "POST" and route == "/admin/settings/network" then
        local b = get_json_body()
        local wan_mode = tostring(b.wan_mode or "dhcp"):lower()
        local pppoe_user = tostring(b.pppoe_user or "")
        local pppoe_pass = tostring(b.pppoe_pass or "")
        local wifi_ssid = tostring(b.wifi_ssid or "")
        local hostname = tostring(b.hostname or "")

        if wan_mode ~= "dhcp" and wan_mode ~= "pppoe" then
            return send_error(400, "wan_mode অবশ্যই dhcp অথবা pppoe হতে হবে")
        end
        if wan_mode == "pppoe" then
            if not pppoe_user:match("^[A-Za-z0-9._@-]+$") or #pppoe_user > 64 then
                return send_error(400, "অবৈধ PPPoE Username (শুধুমাত্র অক্ষর, সংখ্যা, . _ @ - অনুমোদিত)")
            end
            if pppoe_pass == "" or #pppoe_pass > 64 or pppoe_pass:find("['$`\\\r\n]") then
                return send_error(400, "অবৈধ PPPoE Password")
            end
        end
        if wifi_ssid ~= "" and (#wifi_ssid > 32 or wifi_ssid:find("[$`\\\r\n]")) then
            return send_error(400, "অবৈধ WiFi SSID")
        end
        if hostname ~= "" and (not hostname:match("^[A-Za-z0-9-]+$") or #hostname > 32) then
            return send_error(400, "অবৈধ Hostname")
        end

        local cmd = string.format("%s apply %s %s %s %s %s 1",
            sh_quote(UCI_SH), sh_quote(wan_mode), sh_quote(pppoe_user), sh_quote(pppoe_pass), sh_quote(wifi_ssid), sh_quote(hostname))
        local ok, out = run_script(cmd)
        if not ok then
            return send_error(500, "নেটওয়ার্ক কনফিগ প্রয়োগ ব্যর্থ: " .. tostring(out))
        end

        set_setting("wan_mode", wan_mode)
        if wan_mode == "pppoe" then set_setting("pppoe_user", pppoe_user) else set_setting("pppoe_user", "") end
        if wifi_ssid ~= "" then set_setting("wifi_ssid", wifi_ssid) end

        send_json(200, { ok = true, message = "নেটওয়ার্ক ও ওয়াইফাই সেটিংস সফলভাবে আপডেট হয়েছে (15s রোলব্যাক গার্ড সক্রিয়)।" })

    -- WireGuard Endpoints
    elseif method == "GET" and route == "/admin/wireguard/status" then
        local ok, dump = run_script(sh_quote(WG_SH) .. " status")
        local peers = {}
        local iface = {}
        if ok and dump and not DRY_RUN then
            local line_no = 0
            for line in dump:gmatch("[^\r\n]+") do
                line_no = line_no + 1
                local cols = {}
                for field in line:gmatch("[^\t]+") do cols[#cols + 1] = field end
                if line_no == 1 and #cols >= 3 then
                    iface = { public_key = cols[2], listen_port = tonumber(cols[3]) or 0 }
                elseif #cols >= 7 then
                    local hs = tonumber(cols[5]) or 0
                    local now = os.time()
                    peers[#peers + 1] = {
                        public_key = cols[1],
                        endpoint = cols[3],
                        allowed_ips = cols[4],
                        latest_handshake = hs,
                        online = hs > 0 and (now - hs) < 180,
                        rx_bytes = tonumber(cols[6]) or 0,
                        tx_bytes = tonumber(cols[7]) or 0
                    }
                end
            end
        end
        send_json(200, {
            ok = true,
            wg_role = get_setting("wg_role", "none"),
            wg_ip = get_setting("wg_ip", ""),
            wg_hub_endpoint = get_setting("wg_hub_endpoint", ""),
            wg_hub_pubkey = get_setting("wg_hub_pubkey", ""),
            interface = iface,
            peers = json.array(peers)
        })

    elseif method == "POST" and route == "/admin/wireguard/hub" then
        local b = get_json_body()
        local priv = tostring(b.private_key or "")
        local pub = tostring(b.public_key or "")
        local ip_cidr = tostring(b.ip_cidr or "10.8.0.1/24")
        local port = sql_int(b.listen_port, 51820)
        local endpoint_host = tostring(b.public_endpoint or "")

        local ok, out = run_script(string.format("%s setup-hub %s %s %d", sh_quote(WG_SH), sh_quote(priv), sh_quote(ip_cidr), port))
        if not ok then return send_error(500, out) end
        set_setting("wg_role", "hub")
        set_setting("wg_ip", ip_cidr)
        if pub ~= "" then set_setting("wg_hub_pubkey", pub) end
        if endpoint_host ~= "" then set_setting("wg_hub_endpoint", endpoint_host .. ":" .. port) end
        send_json(200, { ok = true, role = "hub", ip_cidr = ip_cidr })

    elseif method == "POST" and route == "/admin/wireguard/spoke" then
        local b = get_json_body()
        local priv = tostring(b.private_key or "")
        local ip_cidr = tostring(b.ip_cidr or "")
        local hub_pub = tostring(b.hub_public_key or "")
        local hub_host = tostring(b.hub_host or "")
        local hub_port = sql_int(b.hub_port, 51820)

        local ok, out = run_script(string.format("%s setup-spoke %s %s %s %s %d",
            sh_quote(WG_SH), sh_quote(priv), sh_quote(ip_cidr), sh_quote(hub_pub), sh_quote(hub_host), hub_port))
        if not ok then return send_error(500, out) end
        set_setting("wg_role", "spoke")
        set_setting("wg_ip", ip_cidr)
        set_setting("wg_hub_pubkey", hub_pub)
        set_setting("wg_hub_endpoint", hub_host .. ":" .. hub_port)
        send_json(200, { ok = true, role = "spoke", ip_cidr = ip_cidr })

    elseif method == "POST" and route == "/admin/wireguard/peer" then
        local b = get_json_body()
        local pub = tostring(b.public_key or "")
        local allowed = tostring(b.allowed_ip or "")
        local desc = tostring(b.label or "peer"):gsub("[^A-Za-z0-9._ -]", "")
        local ok, out = run_script(string.format("%s add-peer %s %s %s", sh_quote(WG_SH), sh_quote(pub), sh_quote(allowed), sh_quote(desc)))
        if not ok then return send_error(500, out) end
        send_json(200, { ok = true, public_key = pub, allowed_ip = allowed })

    elseif method == "POST" and route == "/admin/wireguard/peer/revoke" then
        local b = get_json_body()
        local pub = tostring(b.public_key or "")
        local ok, out = run_script(string.format("%s remove-peer %s", sh_quote(WG_SH), sh_quote(pub)))
        if not ok then return send_error(500, out) end
        send_json(200, { ok = true, revoked = pub })

    else
        send_error(404, "Endpoint not found: " .. method .. " " .. route)
    end
else
    send_error(404, "Unknown route: " .. route)
end
