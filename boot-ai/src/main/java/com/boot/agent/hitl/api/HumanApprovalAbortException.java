package com.boot.agent.hitl.api;

/**
 * Thrown when the human operator explicitly chooses to abort the current agent turn.
 */
public class HumanApprovalAbortException extends RuntimeException {

    public HumanApprovalAbortException(String message) {
        super(message);
    }
}
