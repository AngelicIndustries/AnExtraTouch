# Shader water wakes

This mode simulates a persistent height field and adds its slopes to the shader
pack's water normals. The two faces of a wave reflect different amounts of
light. Complementary adjusts reflection strength from the change in viewing
angle. BSL applies the wake before refraction when that stage is available.
Both keep the pack's water color, opacity and background waves.

The water settings now use the `shader` prefix. Existing `experimental` settings
migrate automatically on load. If both keys exist, the shader setting wins.
The splash setting is `shaderRealisticSplashes` in Water effects / Entry splashes.

Open Water effects / Wakes and swimming ripples to adjust these settings.

- `shaderWaterWakes`: off by default. Enable, then reload the shader pack.
  Reload after disabling it too, to remove the injected code completely.
- `shaderWaterWakeGpu` defaults to on. With shader wakes enabled,
  OpenGL 4.3 or newer runs the simulation on the GPU. Turn this off to force
  CPU simulation. Switching resets the waves and takes effect without a reload.
  Older contexts use the CPU. If the compute shader fails to compile, the
  client logs a warning and uses the CPU for the rest of the session.
- `shaderWaterWakeQuality`: integer samples per block, from 4 to 16,
  default 4. Every integer is supported. The texture width is 32 times this value:
  4 = 128, 6 = 192, 7 = 224, 8 = 256, 12 = 384, 16 = 512. Changes apply live and
  reset the field. The old 0/1/2 presets migrate to 4/6/8 automatically.
- `shaderWaterWakeStrength`: 0 to 3, default 1. Try 2, then 3 for more
  visible ripples. This affects both swimming and boats. Changes apply live
  without resetting the field or adding simulation cost.

All resolutions cover the same 32 x 32 blocks, centered on the render-view entity.
Higher densities retain smaller ripples. A density of 8 uses four times as
many cells as 4. Increase strength to make wakes more visible at the same cost.

Both solvers take two steps per 20 Hz game tick. The pack interpolates between
tick states as it renders each frame. The water shader uses up to five texture
reads per pixel. It skips inactive fields, other materials and water outside
the simulation bounds.

- On the GPU, each active tick sends 4 KiB of water levels and 32 bytes per
  pressure pulse, at most 8 KiB total. Two compute passes update the wave
  heights in full precision and write the RGBA16F texture directly. The two
  state buffers and output texture use 640 KiB at density 4 and 10 MiB at
  density 16. To avoid a GPU readback the simulation stops 20 seconds after
  the last input or when the moving area leaves the field.
- On the CPU, the solver steps a rectangle around moving cells and packs the
  changed region as half floats for upload. It stops when motion falls below
  a threshold. Both modes skip the rolling shoreline scan while idle.

Generation is bounded to 32 nearby entities. Moving living entities, boats and
dropped items push the surface; downward entries make splash ripples. Camera
rotation does not generate waves. Banks, water-level changes and the outer edge
absorb waves. A rising swimmer sends out a rounded ring, even in place.
Rapid bobs share a ring so each crest has time to travel at least one block
before the next stroke. Standing on the bottom and creative flight do not
add strokes. Boats displace more water to either side as they speed up,
leaving a pair of diverging crests. The local player or mount has priority.
When movement and bobbing stop, existing ripples continue to spread and fade.
Waves travel at 1.5 blocks per second. Narrow pressure pulses and damping
help the surface settle behind a swimmer or boat.
The displaced rim balances the depression to avoid a broad
raised patch, and steep normals compress smoothly instead of hitting a hard
per-axis limit. Teleports, world changes, quality changes and shader reloads
reset or discard the affected history. Calm fields skip simulation and uploads.

## Pack support

Adapters recognize the structure of the preprocessed water shader. They
target Complementary Unbound, Complementary Reimagined, Euphoria Patches
and BSL through Angelica.

An unfamiliar structure is left untouched, with a log message, and ordinary AET
wakes remain available. Future pack releases can change the relevant shader code
and may require an adapter update. This is not a universal shader API.

Only exposed source-water surfaces participate. Flowing falls, other fluids,
distant-terrain replacements, and multiple pools stacked within one X/Z column
are outside this initial implementation. A column tracks one exposed surface;
height checks prevent it from shading a different pool above or below it.

The existing `waterWakesEnabled` controls ordinary wake trails. The shader wake
switch is independent. On a supported active pack it replaces ordinary water
wake overlays; other fluids retain their existing rendering. It does not alter
coastal waves, rain ripples or splash particles.

## Validation

An isolated client rendered swimming and boat wakes in Complementary Unbound
r5.10 and BSL v10.1.8. Both packs compiled with rain ripples and wakes enabled
together. In BSL both samplers were active during rain. Complementary also
ran with wakes alone and switched between densities 4 and 8 without a reload.

Earlier checks with Angelica 2.2.43 covered Complementary Unbound and Reimagined
r5.9.3, both with and without Euphoria Patches 1.10.5, and BSL v10.1.5. Those
checks included migration from preset 1 to density 6, live resizing, shader
reloads and disabling the feature. These older versions have not been retested
with the new reflection response.

The GPU path was checked in an isolated Angelica 2.2.47 client with
Complementary Unbound r5.10 and BSL v10.1.8, including a live CPU switch,
densities 4 and 16, shader reloads, and rain. An offscreen check replayed
130 ticks of swimming, boat travel and scrolling past a bank at densities
4, 8 and 16. The maximum sampled height difference from the CPU solver
was below 0.000003 blocks.

An isolated OpenGL timer on an RTX 4070 Ti measured median GPU times of
0.011, 0.015 and 0.033 ms per tick at those densities with three boat
impulses. The timing covers the input update and both compute passes.
It excludes world queries, driver submission and drawing the water.

Unit tests cover calm fields, propagation and decay, bounded moving inputs at every
integer density from 4 through 16, swimming in place (including slow bobs),
hull direction, sampling bounds, stopping strokes, camera translation,
teleports, banks, different water levels, and
shader adapter rejection of unknown or ambiguous programs.

Visual checks should include straight swimming, turns, stopping, jumping into a
pool, boats, other players, underwater viewing, first/third person, shorelines,
shader reload, quality changes and disabling the mode. Shader compilation alone
does not establish identical appearance between packs: each supplies its own
water material and reflections.

## Rain ripples

In Water effects / Rain and drip ripples, turn on `shaderRainRipples`
and reload the shader pack. This switch is off by default and works
independently of water wakes. Reload the pack after disabling the switch
to remove the shader code.

- `rainRipplesEnabled` controls raindrops. Rain intensity, particle settings,
  roofs and snowy biomes affect where they land.
- `waterDripRipplesEnabled` controls water impacts from falling drips, including
  wet entities. These use shader ripples even in clear weather and with rain
  ripples off. The falling particles themselves are unchanged.

Rain and drips use the same water shader adapters as wakes. Each impact bends
the surface normal to form a thin crest and a weaker trailing ring. The size
varies by drop. Highlights leave the pack's water opacity unchanged.
`rainRippleDensity` controls how often drops land and `waterRippleAlpha`
controls the strength of both effects. Both apply live.
Other fluids and unsupported packs keep the regular ripple effect.

The client sends a 48 x 48 RGBA8 texture (9 KiB) once per active game tick.
Each half-block cell holds one impact. Heavy rain can fill more cells but
cannot restart a fresh ring. Only nearby water samples the texture, with up
to four reads per pixel. The shader interpolates each ring between ticks.
