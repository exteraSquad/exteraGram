package org.icegram.messenger.xray;

import org.json.JSONObject;

final class XrayLadderState {
    enum Tier { XRAY, AUTO, DIRECT, BLOCKED }

    Tier tier = Tier.XRAY;
    String reason = "selected";
    int failures;
    int recoveryWins;
    int recoveryAttempt;
    Tier recoveryTarget;
    long nextRecovery;
    long lastEvidence;
    long recoveryEvidence;

    XrayLadderState() {}

    XrayLadderState copy() {
        XrayLadderState result = new XrayLadderState();
        result.tier = tier;
        result.reason = reason;
        result.failures = failures;
        result.recoveryWins = recoveryWins;
        result.recoveryAttempt = recoveryAttempt;
        result.recoveryTarget = recoveryTarget;
        result.nextRecovery = nextRecovery;
        result.lastEvidence = lastEvidence;
        result.recoveryEvidence = recoveryEvidence;
        return result;
    }

    XrayLadderState(JSONObject value) {
        try { tier = Tier.valueOf(value.optString("tier", "XRAY")); } catch (Exception ignored) {}
        reason = value.optString("reason", "selected");
        failures = value.optInt("failures");
        recoveryWins = value.optInt("recoveryWins");
        recoveryAttempt = value.optInt("recoveryAttempt");
        nextRecovery = value.optLong("nextRecovery");
        lastEvidence = value.optLong("lastEvidence");
        recoveryEvidence = value.optLong("recoveryEvidence");
        try { recoveryTarget = Tier.valueOf(value.optString("recoveryTarget")); } catch (Exception ignored) {}
    }

    JSONObject json() throws Exception {
        return new JSONObject().put("tier", tier.name()).put("reason", reason).put("failures", failures)
                .put("recoveryWins", recoveryWins).put("recoveryAttempt", recoveryAttempt)
                .put("nextRecovery", nextRecovery).put("lastEvidence", lastEvidence)
                .put("recoveryEvidence", recoveryEvidence)
                .put("recoveryTarget", recoveryTarget == null ? "" : recoveryTarget.name());
    }

    boolean recoveryDue(long now) { return tier != Tier.XRAY && now >= nextRecovery; }

    boolean currentCheck(boolean success, long evidence, boolean autoAvailable, boolean allowDirect,
                         long now, XrayStability.Parameters parameters) {
        if (!allowDirect && tier == Tier.DIRECT) {
            move(Tier.BLOCKED, "direct_blocked", now, parameters);
            return true;
        }
        if (evidence <= lastEvidence || evidence > now || tier == Tier.DIRECT || tier == Tier.BLOCKED) return false;
        lastEvidence = evidence;
        failures = success ? 0 : failures + 1;
        if (failures < parameters.failures) return false;
        if (tier == Tier.XRAY) move(autoAvailable ? Tier.AUTO : allowDirect ? Tier.DIRECT : Tier.BLOCKED, "xray_failed", now, parameters);
        else move(allowDirect ? Tier.DIRECT : Tier.BLOCKED, "auto_failed", now, parameters);
        return true;
    }

    boolean recovery(Tier stableUpper, long now, XrayStability.Parameters parameters) {
        return recovery(stableUpper, now, now, parameters);
    }

    boolean recovery(Tier stableUpper, long evidence, long now, XrayStability.Parameters parameters) {
        if (!recoveryDue(now)) return false;
        if (stableUpper != null && stableUpper.ordinal() < tier.ordinal()) {
            if (evidence <= recoveryEvidence || evidence > now) return false;
            recoveryEvidence = evidence;
            if (stableUpper != recoveryTarget) recoveryWins = 0;
            recoveryTarget = stableUpper;
            recoveryWins++;
            recoveryAttempt = 0;
            nextRecovery = now + parameters.cooldown;
            if (recoveryWins >= parameters.wins) {
                move(stableUpper, "upper_stable", now, parameters);
                return true;
            }
        } else {
            recoveryWins = 0;
            recoveryTarget = null;
            recoveryAttempt = Math.min(6, recoveryAttempt + 1);
            nextRecovery = now + Math.min(120 * 60_000L, parameters.cooldown * (1L << recoveryAttempt));
        }
        return false;
    }

    private void move(Tier target, String cause, long now, XrayStability.Parameters parameters) {
        tier = target;
        reason = cause;
        failures = 0;
        recoveryWins = 0;
        recoveryAttempt = 0;
        recoveryTarget = null;
        lastEvidence = 0;
        recoveryEvidence = 0;
        nextRecovery = now + parameters.cooldown;
    }
}
