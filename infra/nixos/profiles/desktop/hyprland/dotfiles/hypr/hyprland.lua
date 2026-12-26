-- Hyprland >= 0.57 only reads Lua configs (hyprlang support was removed).
-- The polkit agent is not started here: polkit_gnome's XDG autostart entry starts it
-- (since 26.11 that entry is no longer skipped outside GNOME).

local mod = "SUPER"
local terminal = "ghostty"
local launcher = "wofi --show drun"
local editor = "codium"

local function key(mods, k)
    if mods == "" then return k end
    return mods .. " + " .. k
end

hl.config({
    misc = {
        disable_splash_rendering = true,
    },
})

hl.on("hyprland.start", function()
    hl.exec_cmd("waybar")
    hl.exec_cmd("mako")
    hl.exec_cmd("hyprpaper")
    hl.exec_cmd("hypridle")
    --: automatically lock the screen to simulate a consistent login/lock experience
    hl.exec_cmd("hyprlock")
end)

-- ---- APPLICATIONS / WINDOW MANAGEMENT ----

hl.bind(key(mod, "C"), hl.dsp.exec_cmd(editor))
hl.bind(key(mod, "RETURN"), hl.dsp.exec_cmd(terminal))
hl.bind(key(mod, "D"), hl.dsp.exec_cmd(launcher))
hl.bind(key(mod, "B"), hl.dsp.exec_cmd("google-chrome-stable"))
hl.bind(key(mod, "Q"), hl.dsp.window.close())
hl.bind(key(mod, "SHIFT + E"), hl.dsp.exit())
hl.bind(key(mod, "F"), hl.dsp.window.fullscreen())
hl.bind(key(mod, "SHIFT + F"), hl.dsp.window.float({ action = "toggle" }))

local directions = { H = "left", L = "right", K = "up", J = "down" }
for k, dir in pairs(directions) do
    hl.bind(key(mod, k), hl.dsp.focus({ direction = dir }))
    hl.bind(key(mod, "SHIFT + " .. k), hl.dsp.window.swap({ direction = dir }))
end

hl.bind(key(mod, "minus"), hl.dsp.window.resize({ x = -40, y = 0, relative = true }), { repeating = true })
hl.bind(key(mod, "equal"), hl.dsp.window.resize({ x = 40, y = 0, relative = true }), { repeating = true })
hl.bind(key(mod, "SHIFT + minus"), hl.dsp.window.resize({ x = 0, y = -40, relative = true }), { repeating = true })
hl.bind(key(mod, "SHIFT + equal"), hl.dsp.window.resize({ x = 0, y = 40, relative = true }), { repeating = true })

hl.bind(key(mod, "mouse:272"), hl.dsp.window.drag(), { mouse = true })
hl.bind(key(mod, "mouse:273"), hl.dsp.window.resize(), { mouse = true })

-- ---- AUDIO ----

hl.bind("XF86AudioRaiseVolume", hl.dsp.exec_cmd("pactl set-sink-volume @DEFAULT_SINK@ +5%"))
hl.bind("XF86AudioLowerVolume", hl.dsp.exec_cmd("pactl set-sink-volume @DEFAULT_SINK@ -5%"))
hl.bind("XF86AudioMute", hl.dsp.exec_cmd("pactl set-sink-mute @DEFAULT_SINK@ toggle"))

-- ---- WORKSPACES ----

for i = 1, 9 do
    hl.bind(key(mod, tostring(i)), hl.dsp.focus({ workspace = i }))
    hl.bind(key(mod, "SHIFT + " .. i), hl.dsp.window.move({ workspace = i }))
end

-- ---- SCREENSHOTS ----

-- Full screen → file
hl.bind(key(mod, "S"), hl.dsp.exec_cmd("grim ~/Pictures/screenshot-$(date +%s).png"))

-- Region select → file
hl.bind(key(mod, "SHIFT + S"), hl.dsp.exec_cmd('grim -g "$(slurp)" ~/Pictures/screenshot-$(date +%s).png'))

-- Region select → clipboard
hl.bind(key(mod, "CTRL + S"), hl.dsp.exec_cmd('grim -g "$(slurp)" - | wl-copy'))

hl.bind(key(mod, "CTRL + L"), hl.dsp.exec_cmd("hyprlock"))
