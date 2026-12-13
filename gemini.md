# Workflow & Token/Rate-Limit Rules
- **One Phase Per Turn:** Execute ONLY ONE Phase from the user's plan, then STOP and wait for the user to say "continue". Never run multiple phases in one go.
- **Batch Tool Calls:** Read or write related files in parallel within a single turn instead of making sequential one-by-one calls.
- **Never Read Huge Headers:** NEVER read `external/vulkan/vulkan_core.h` or files in `external/` in full. If you need to verify a Vulkan 1.3 struct or flag, run a single short `grep -n -A 12 "<Symbol>" external/vulkan/vulkan_core.h` command.
- **Keep Context Lean:** Avoid printing full generated files back in chat explanations; summarize briefly in 2-3 lines.
