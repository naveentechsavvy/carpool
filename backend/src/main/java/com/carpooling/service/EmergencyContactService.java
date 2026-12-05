package com.carpooling.service;

import com.carpooling.dto.UserDtos;
import com.carpooling.entity.EmergencyContact;
import com.carpooling.exception.ApiException;
import com.carpooling.mapper.UserMapper;
import com.carpooling.repository.EmergencyContactRepository;
import com.carpooling.repository.UserRepository;
import com.carpooling.validation.PhoneNumbers;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
public class EmergencyContactService {

    static final int MAX_CONTACTS = 5;

    private final EmergencyContactRepository repo;
    private final UserRepository users;

    public EmergencyContactService(EmergencyContactRepository repo, UserRepository users) {
        this.repo = repo;
        this.users = users;
    }

    @Transactional(readOnly = true)
    public List<UserDtos.EmergencyContactResponse> list(UUID userId) {
        return repo.findForUser(userId).stream().map(UserMapper::contact).toList();
    }

    @Transactional
    public UserDtos.EmergencyContactResponse add(UUID userId, UserDtos.EmergencyContactRequest req) {
        if (repo.countByUserId(userId) >= MAX_CONTACTS) {
            throw ApiException.badRequest("TOO_MANY_CONTACTS", "You can add up to " + MAX_CONTACTS + " emergency contacts");
        }
        String phone = validatePhone(userId, req.phone());
        if (repo.existsByUserIdAndPhone(userId, phone)) {
            throw ApiException.conflict("CONTACT_EXISTS", "This contact is already added");
        }
        EmergencyContact c = new EmergencyContact(userId);
        apply(c, req, phone);
        return UserMapper.contact(repo.save(c));
    }

    @Transactional
    public UserDtos.EmergencyContactResponse update(UUID userId, UUID contactId, UserDtos.EmergencyContactRequest req) {
        EmergencyContact c = repo.findByIdAndUserId(contactId, userId)
                .orElseThrow(() -> ApiException.notFound("Emergency contact"));
        String phone = validatePhone(userId, req.phone());
        if (!phone.equals(c.getPhone()) && repo.existsByUserIdAndPhone(userId, phone)) {
            throw ApiException.conflict("CONTACT_EXISTS", "This contact is already added");
        }
        apply(c, req, phone);
        return UserMapper.contact(c);
    }

    @Transactional
    public void delete(UUID userId, UUID contactId) {
        EmergencyContact c = repo.findByIdAndUserId(contactId, userId)
                .orElseThrow(() -> ApiException.notFound("Emergency contact"));
        repo.delete(c);
    }

    private String validatePhone(UUID userId, String raw) {
        String phone = PhoneNumbers.normalize(raw);
        String own = users.findById(userId).map(u -> u.getPhone()).orElse(null);
        if (phone.equals(own)) {
            throw ApiException.badRequest("OWN_NUMBER", "Use someone else's number as your emergency contact");
        }
        return phone;
    }

    private static void apply(EmergencyContact c, UserDtos.EmergencyContactRequest req, String phone) {
        c.setName(req.name().trim());
        c.setPhone(phone);
        c.setRelationship(AuthService.blankToNull(req.relationship()));
    }
}
