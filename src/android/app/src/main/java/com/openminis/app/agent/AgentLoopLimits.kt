package com.openminis.app.agent

/**
 * The agent loop's hard tool-round ceiling, shared by the main chat
 * and sub-agent helpers / scheduled jobs (HelperRunner.MAX_TURNS), so
 * the two cannot drift apart.
 *
 * Mirrors iOS AIChatViewModel.maxAgentTurns (and helperMaxTurns, defined as
 * it). Was 500 (FEAT-261021-01: raised 200 -> 500 as a backstop behind
 * ToolLoopDetector); 2026-12-06 lowered to 100 — the configurable
 * [AgentTurnBudget.DEFAULT_MAX_TURNS]. 500 meant one runaway tool loop
 * could run for tens of minutes and burn hundreds of thousands of tokens
 * before anything stopped it; the time (30 min) and token (200k) budgets
 * in [AgentTurnBudget] are the other two brakes. This constant is only
 * the fallback ceiling when no configured budget is in play; the live
 * limit is [AgentTurnBudget.load].
 */
object AgentLoopLimits {
    const val MAX_AGENT_TURNS = AgentTurnBudget.DEFAULT_MAX_TURNS
}
