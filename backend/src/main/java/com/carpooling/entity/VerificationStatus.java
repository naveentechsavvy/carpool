package com.carpooling.entity;

/** Admin review state of a driver licence or a vehicle. Only APPROVED counts as "verified". */
public enum VerificationStatus {
    PENDING, APPROVED, REJECTED
}
