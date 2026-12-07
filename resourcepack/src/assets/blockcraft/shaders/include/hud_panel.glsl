#ifndef BLOCKCRAFT_HUD_PANEL_GLSL
#define BLOCKCRAFT_HUD_PANEL_GLSL

// Every GUI text colour the text shader reads as an instruction rather than a colour. Ordinary text must avoid them and
// the quarter-bright shadows the client derives from them.
//
//   red  green  blue        meaning                                                      written by
//   231  row    176 + tint  a panel in the top-left corner, on a boss bar line           HudPanel.Corner.TOP_LEFT
//   233  row    176 + tint  a panel in the top-right corner, on a boss bar line          HudPanel.Corner.TOP_RIGHT
//   232  row    176 + tint  a panel in the bottom-right corner, on the action bar        HudPanel.Corner.BOTTOM_RIGHT
//   235  row    176 + tint  the same, doubled where the GUI is wide enough for it        HudPanel.Corner.BOTTOM_RIGHT_DOUBLED
//   234  row    176 + tint  a panel above the hotbar's middle, on the action bar         HudPanel.Corner.BOTTOM_CENTRE
//   231  1-5    197         a text effect from text_effect.glsl                          nothing yet
//
// Blue 176 to 183 is a panel tint, an index into BLOCKCRAFT_PANEL_TINTS in the order of HudPanel.Tint. Blue 197 is a
// text effect and never a tint.
//
// The server starts a panel in the screen's middle and lays it out to take no width; a right-hand panel's glyphs lie
// left of its start. Each glyph hangs row pixels below the panel's top: a glyph placed lower by its font would leave
// the line that the shader finds it by.
const int BLOCKCRAFT_TOP_LEFT_RED = 231;
const int BLOCKCRAFT_BOTTOM_RIGHT_RED = 232;
const int BLOCKCRAFT_TOP_RIGHT_RED = 233;
const int BLOCKCRAFT_BOTTOM_CENTRE_RED = 234;
const int BLOCKCRAFT_BOTTOM_RIGHT_DOUBLED_RED = 235;
const int BLOCKCRAFT_PANEL_FIRST_TINT = 176;
const int BLOCKCRAFT_PANEL_TINT_COUNT = 8;
const vec3 BLOCKCRAFT_PANEL_TINTS[BLOCKCRAFT_PANEL_TINT_COUNT] = vec3[](
    vec3(1.0),                          // WHITE
    vec3(0.6),                          // DIMMED
    vec3(85.0, 255.0, 255.0) / 255.0,   // AQUA
    vec3(255.0, 85.0, 85.0) / 255.0,    // RED
    vec3(255.0, 170.0, 0.0) / 255.0,    // GOLD
    vec3(0.12),                         // SHADOW
    vec3(255.0, 255.0, 85.0) / 255.0,   // YELLOW
    vec3(1.0)                           // LABEL, white: an ability's name, which a narrow GUI leaves out
);
const int BLOCKCRAFT_SHADOW_TINT = 5;
const int BLOCKCRAFT_LABEL_TINT = 7;

// Each panel's corner, from the screen's corner of the same name. The bottom-right panel hangs from
// HudPanel.BOTTOM_RIGHT_HEIGHT pixels above its margin, the top of a full column of Sternenfront's ability tiles.
const vec2 BLOCKCRAFT_TOP_LEFT_CORNER = vec2(4.0, 4.0);
const vec2 BLOCKCRAFT_TOP_RIGHT_CORNER = vec2(-4.0, 4.0);
const float BLOCKCRAFT_BOTTOM_RIGHT_HEIGHT = 108.0;
const float BLOCKCRAFT_BOTTOM_RIGHT_MARGIN = 3.0;

// The bottom-centre panel's rows count from the top of a space BLOCKCRAFT_CENTRE_AREA pixels tall whose bottom lies
// just above the hearts and food, which the client draws over the action bar, so the server grows a panel upwards by
// starting it further down that space. HudPanel.BOTTOM_CENTRE_AREA and BOTTOM_CENTRE_BOTTOM hold the same numbers.
const float BLOCKCRAFT_CENTRE_BOTTOM = 42.0;
const float BLOCKCRAFT_CENTRE_AREA = 128.0;

// The ability names stand left of their tiles, level with the hotbar and the food bar. They need a tile, a gap and the
// widest name AbilityPanel draws between the hotbar's right end and the margin; a narrower GUI, such as a 4:3 or 5:4
// window at its automatic scale, leaves them out with their shadows, the only shadows that panel draws.
const float BLOCKCRAFT_HOTBAR_HALF = 91.0;
const float BLOCKCRAFT_ABILITY_NAME_WIDTH = 68.0;
const float BLOCKCRAFT_ABILITY_NAME_ROOM = 24.0 + 4.0 + BLOCKCRAFT_ABILITY_NAME_WIDTH;

// A doubled bottom-right panel is at most HudPanel.DOUBLED_WIDTH wide at its own size. It is drawn twice as large about
// the corner only where that still leaves the hotbar and the food bar above it clear and takes at most
// BLOCKCRAFT_DOUBLED_PANEL_PERCENT of the GUI's width, which needs a GUI 854 wide. A 16:9 screen therefore doubles it
// up to GUI scale 2 at 1080 rows and up to scale 3 at 1440, and draws it at its own size at its automatic scale.
const float BLOCKCRAFT_DOUBLED_PANEL_WIDTH = 64.0;
const float BLOCKCRAFT_DOUBLED_PANEL_PERCENT = 15.0;

// Where the client draws the lines that carry panels: boss bar text lines from 3 pixels below the screen's top and 19
// apart, and the action bar 72 pixels above its bottom. A panel's vertices, shadows included, lie from one pixel above
// their line's top to 17 below it, so a vertex came from the last line that starts no more than a pixel below it.
const float BLOCKCRAFT_BOSS_BAR_TOP = 3.0;
const float BLOCKCRAFT_BOSS_BAR_PITCH = 19.0;
const float BLOCKCRAFT_ABOVE_LINE = 1.0;
const float BLOCKCRAFT_ACTION_BAR_TOP = 72.0;

int blockcraft_panel_tint(ivec3 marker) {
    int tint = marker.b - BLOCKCRAFT_PANEL_FIRST_TINT;
    bool panel = marker.r == BLOCKCRAFT_TOP_LEFT_RED || marker.r == BLOCKCRAFT_BOTTOM_RIGHT_RED || marker.r == BLOCKCRAFT_TOP_RIGHT_RED
            || marker.r == BLOCKCRAFT_BOTTOM_CENTRE_RED || marker.r == BLOCKCRAFT_BOTTOM_RIGHT_DOUBLED_RED;
    return panel && tint >= 0 && tint < BLOCKCRAFT_PANEL_TINT_COUNT ? tint : -1;
}

// The client centres a line on half its rounded-up GUI size, while the projection spans the unrounded one.
vec2 blockcraft_gui_size(mat4 projection) {
    return ceil(2.0 / abs(vec2(projection[0][0], projection[1][1])) - 0.001);
}

bool blockcraft_panel_hidden(ivec3 marker, int tint, mat4 projection) {
    bool name = marker.r == BLOCKCRAFT_BOTTOM_RIGHT_RED && (tint == BLOCKCRAFT_LABEL_TINT || tint == BLOCKCRAFT_SHADOW_TINT);
    return name && blockcraft_gui_size(projection).x / 2.0 - BLOCKCRAFT_HOTBAR_HALF
            < BLOCKCRAFT_BOTTOM_RIGHT_MARGIN + BLOCKCRAFT_ABILITY_NAME_ROOM;
}

float blockcraft_panel_scale(ivec3 marker, vec2 gui) {
    float doubled = 2.0 * BLOCKCRAFT_DOUBLED_PANEL_WIDTH;
    bool room = gui.x / 2.0 - BLOCKCRAFT_HOTBAR_HALF >= BLOCKCRAFT_BOTTOM_RIGHT_MARGIN + doubled;
    // Both sides are whole numbers, which a float holds exactly, so a panel at exactly its share stays doubled.
    bool small = 100.0 * doubled <= BLOCKCRAFT_DOUBLED_PANEL_PERCENT * gui.x;
    return marker.r == BLOCKCRAFT_BOTTOM_RIGHT_DOUBLED_RED && room && small ? 2.0 : 1.0;
}

vec2 blockcraft_panel_position(vec2 position, ivec3 marker, mat4 projection) {
    vec2 gui = blockcraft_gui_size(projection);
    float fromMiddle = position.x - floor(gui.x / 2.0);
    if (marker.r == BLOCKCRAFT_BOTTOM_RIGHT_RED || marker.r == BLOCKCRAFT_BOTTOM_RIGHT_DOUBLED_RED) {
        float lineTop = gui.y - BLOCKCRAFT_ACTION_BAR_TOP;
        vec2 fromAnchor = vec2(fromMiddle, float(marker.g) + position.y - lineTop - BLOCKCRAFT_BOTTOM_RIGHT_HEIGHT);
        return gui - BLOCKCRAFT_BOTTOM_RIGHT_MARGIN + blockcraft_panel_scale(marker, gui) * fromAnchor;
    }
    if (marker.r == BLOCKCRAFT_BOTTOM_CENTRE_RED) {
        float lineTop = gui.y - BLOCKCRAFT_ACTION_BAR_TOP;
        vec2 top = vec2(floor(gui.x / 2.0), gui.y - BLOCKCRAFT_CENTRE_BOTTOM - BLOCKCRAFT_CENTRE_AREA);
        return top + vec2(fromMiddle, float(marker.g) + position.y - lineTop);
    }
    float lineTop = BLOCKCRAFT_BOSS_BAR_TOP + BLOCKCRAFT_BOSS_BAR_PITCH
            * floor((position.y - BLOCKCRAFT_BOSS_BAR_TOP + BLOCKCRAFT_ABOVE_LINE) / BLOCKCRAFT_BOSS_BAR_PITCH);
    if (marker.r == BLOCKCRAFT_TOP_RIGHT_RED) {
        return vec2(gui.x, 0.0) + BLOCKCRAFT_TOP_RIGHT_CORNER + vec2(fromMiddle, float(marker.g) + position.y - lineTop);
    }
    return BLOCKCRAFT_TOP_LEFT_CORNER + vec2(fromMiddle, float(marker.g) + position.y - lineTop);
}

#endif
