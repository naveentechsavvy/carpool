package com.carpooling.controller;

import com.carpooling.dto.CommonDtos;
import com.carpooling.dto.UserDtos;
import com.carpooling.security.CurrentUserId;
import com.carpooling.service.EmergencyContactService;
import com.carpooling.service.UserService;
import com.carpooling.service.WomenVerificationService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;

@RestController
@Tag(name = "Users & profile")
public class UserController {

    private final UserService users;
    private final EmergencyContactService contacts;
    private final WomenVerificationService women;
    private final com.carpooling.service.AccountDeletionService accountDeletion;

    public UserController(UserService users, EmergencyContactService contacts, WomenVerificationService women,
                          com.carpooling.service.AccountDeletionService accountDeletion) {
        this.accountDeletion = accountDeletion;
        this.users = users;
        this.contacts = contacts;
        this.women = women;
    }

    @GetMapping("/api/v1/me")
    public UserDtos.MeResponse me(@CurrentUserId UUID me) {
        return users.me(me);
    }

    @PutMapping("/api/v1/me")
    public UserDtos.MeResponse update(@CurrentUserId UUID me, @Valid @RequestBody UserDtos.UpdateProfileRequest req) {
        return users.updateProfile(me, req);
    }

    @PutMapping(value = "/api/v1/me/photo", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public UserDtos.MeResponse photo(@CurrentUserId UUID me, @RequestPart("file") MultipartFile file) {
        return users.uploadPhoto(me, file);
    }

    @DeleteMapping("/api/v1/me/photo")
    public UserDtos.MeResponse removePhoto(@CurrentUserId UUID me) {
        return users.removePhoto(me);
    }

    /** Accept the current Terms of Service and Privacy Policy (accounts made earlier, or after the terms changed). */
    @PostMapping("/api/v1/me/accept-terms")
    public UserDtos.MeResponse acceptTerms(@CurrentUserId UUID me) {
        return users.acceptTerms(me);
    }

    // ---- email verification

    @PostMapping("/api/v1/me/email/send-code")
    public com.carpooling.dto.AuthDtos.SendOtpResponse sendEmailCode(@CurrentUserId UUID me) {
        return new com.carpooling.dto.AuthDtos.SendOtpResponse("We sent a 6-digit code to your email.",
                users.sendEmailCode(me), false);
    }

    @PostMapping("/api/v1/me/email/verify")
    public UserDtos.MeResponse verifyEmail(@CurrentUserId UUID me,
                                           @Valid @RequestBody com.carpooling.dto.AuthDtos.VerifyEmailRequest req) {
        return users.verifyEmail(me, req.code());
    }

    // ---- women-only section

    @GetMapping("/api/v1/me/women-verification")
    public UserDtos.WomenStatus womenStatus(@CurrentUserId UUID me) {
        return women.status(me);
    }

    @PostMapping(value = "/api/v1/me/women-verification", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public UserDtos.WomenStatus submitWomenVerification(@CurrentUserId UUID me,
                                                       @RequestPart("document") MultipartFile document) {
        return women.submit(me, document);
    }

    @GetMapping("/api/v1/me/women-verification/document")
    public ResponseEntity<byte[]> womenDocument(@CurrentUserId UUID me) {
        return FileResponses.inline(women.document(me));
    }

    @PutMapping("/api/v1/me/women-preferences")
    public UserDtos.WomenStatus womenPreferences(@CurrentUserId UUID me,
                                                 @RequestBody UserDtos.WomenPreferencesRequest req) {
        return women.setFemalePassengersOnly(me, req.femalePassengersOnly());
    }

    @PostMapping("/api/v1/me/password")
    public CommonDtos.MessageResponse changePassword(@CurrentUserId UUID me,
                                                     @Valid @RequestBody UserDtos.ChangePasswordRequest req) {
        users.changePassword(me, req);
        return new CommonDtos.MessageResponse("Password changed. Other devices have been logged out.");
    }

    @PostMapping("/api/v1/me/deactivate")
    public CommonDtos.MessageResponse deactivate(@CurrentUserId UUID me, @Valid @RequestBody UserDtos.DeactivateRequest req) {
        users.deactivate(me, req);
        return new CommonDtos.MessageResponse("Your account is deactivated. Log in again any time to reactivate it.");
    }

    /** Permanently deletes the account and erases the user's personal data (Google Play requirement). */
    @PostMapping("/api/v1/me/delete")
    public CommonDtos.MessageResponse deleteAccount(@CurrentUserId UUID me,
                                                    @Valid @RequestBody UserDtos.DeleteAccountRequest req) {
        accountDeletion.deleteBySelf(me, req.password(), req.confirm());
        return new CommonDtos.MessageResponse("Your account and personal data have been deleted.");
    }

    @GetMapping("/api/v1/users/{userId}")
    public UserDtos.PublicProfileResponse profile(@PathVariable UUID userId) {
        return users.publicProfile(userId);
    }

    @GetMapping("/api/v1/users/{userId}/photo")
    public ResponseEntity<byte[]> userPhoto(@PathVariable UUID userId) {
        return FileResponses.inline(users.photo(userId));
    }

    @GetMapping("/api/v1/users/{userId}/reviews")
    public CommonDtos.PageResponse<UserDtos.ReviewResponse> reviews(@PathVariable UUID userId,
                                                                   @RequestParam(defaultValue = "0") @Min(0) int page,
                                                                   @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return users.reviews(userId, page, size);
    }

    // ---- emergency contacts

    @GetMapping("/api/v1/me/emergency-contacts")
    public List<UserDtos.EmergencyContactResponse> contacts(@CurrentUserId UUID me) {
        return contacts.list(me);
    }

    @PostMapping("/api/v1/me/emergency-contacts")
    @ResponseStatus(HttpStatus.CREATED)
    public UserDtos.EmergencyContactResponse addContact(@CurrentUserId UUID me,
                                                        @Valid @RequestBody UserDtos.EmergencyContactRequest req) {
        return contacts.add(me, req);
    }

    @PutMapping("/api/v1/me/emergency-contacts/{contactId}")
    public UserDtos.EmergencyContactResponse updateContact(@CurrentUserId UUID me, @PathVariable UUID contactId,
                                                           @Valid @RequestBody UserDtos.EmergencyContactRequest req) {
        return contacts.update(me, contactId, req);
    }

    @DeleteMapping("/api/v1/me/emergency-contacts/{contactId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteContact(@CurrentUserId UUID me, @PathVariable UUID contactId) {
        contacts.delete(me, contactId);
    }
}
