package com.carpooling.service;

import com.carpooling.entity.AuditLog;
import com.carpooling.repository.AuditLogRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/** Records admin actions and key platform events. Joins the caller's transaction, so it rolls back with it. */
@Service
public class AuditService {

    private final AuditLogRepository repo;

    public AuditService(AuditLogRepository repo) {
        this.repo = repo;
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public void record(UUID actorId, String action, String targetType, Object targetId, String details) {
        String d = details == null ? null : (details.length() > 1000 ? details.substring(0, 1000) : details);
        repo.save(new AuditLog(actorId, action, targetType, targetId == null ? null : targetId.toString(), d));
    }
}
