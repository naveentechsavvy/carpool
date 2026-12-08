package com.carpooling.controller;

import com.carpooling.dto.VehicleDtos;
import com.carpooling.entity.VehicleDocument;
import com.carpooling.security.CurrentUserId;
import com.carpooling.service.DriverService;
import com.carpooling.service.VehicleService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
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

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@RestController
@Tag(name = "Driver registration & vehicles")
public class DriverVehicleController {

    private final DriverService drivers;
    private final VehicleService vehicles;

    public DriverVehicleController(DriverService drivers, VehicleService vehicles) {
        this.drivers = drivers;
        this.vehicles = vehicles;
    }

    // ---- driver licence ("register as a driver")

    @PostMapping(value = "/api/v1/driver/verification", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public VehicleDtos.DriverVerificationResponse submitLicence(
            @CurrentUserId UUID me,
            @RequestParam String licenceNumber,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate licenceExpiry,
            @RequestPart("document") MultipartFile document,
            @RequestParam(required = false) String covers) {
        return drivers.submit(me, licenceNumber, licenceExpiry, document, covers);
    }

    @PostMapping("/api/v1/driver/verification/bike")
    public VehicleDtos.DriverVerificationResponse requestBike(@CurrentUserId UUID me) {
        return drivers.requestBike(me);
    }

    @GetMapping("/api/v1/driver/verification")
    public VehicleDtos.DriverVerificationResponse licence(@CurrentUserId UUID me) {
        return drivers.get(me);
    }

    @GetMapping("/api/v1/driver/verification/document")
    public ResponseEntity<byte[]> licenceDocument(@CurrentUserId UUID me) {
        return FileResponses.inline(drivers.document(me));
    }

    // ---- vehicles

    @PostMapping("/api/v1/vehicles")
    @ResponseStatus(HttpStatus.CREATED)
    public VehicleDtos.VehicleResponse create(@CurrentUserId UUID me, @Valid @RequestBody VehicleDtos.VehicleRequest req) {
        return vehicles.create(me, req);
    }

    @GetMapping("/api/v1/vehicles")
    public List<VehicleDtos.VehicleResponse> mine(@CurrentUserId UUID me) {
        return vehicles.list(me);
    }

    @GetMapping("/api/v1/vehicles/{vehicleId}")
    public VehicleDtos.VehicleResponse get(@CurrentUserId UUID me, @PathVariable UUID vehicleId) {
        return vehicles.get(me, vehicleId);
    }

    @PutMapping("/api/v1/vehicles/{vehicleId}")
    public VehicleDtos.VehicleResponse update(@CurrentUserId UUID me, @PathVariable UUID vehicleId,
                                              @Valid @RequestBody VehicleDtos.VehicleRequest req) {
        return vehicles.update(me, vehicleId, req);
    }

    @DeleteMapping("/api/v1/vehicles/{vehicleId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(@CurrentUserId UUID me, @PathVariable UUID vehicleId) {
        vehicles.remove(me, vehicleId);
    }

    @PostMapping(value = "/api/v1/vehicles/{vehicleId}/documents", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public VehicleDtos.DocumentResponse upload(@CurrentUserId UUID me, @PathVariable UUID vehicleId,
                                               @RequestParam VehicleDocument.Type type,
                                               @RequestPart("file") MultipartFile file,
                                               @RequestParam(required = false) String plateRead) {
        return vehicles.uploadDocument(me, vehicleId, type, file, plateRead);
    }

    @GetMapping("/api/v1/vehicles/{vehicleId}/documents/{documentId}/content")
    public ResponseEntity<byte[]> document(@CurrentUserId UUID me, Authentication auth, @PathVariable UUID vehicleId,
                                           @PathVariable UUID documentId) {
        boolean admin = auth.getAuthorities().stream().anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
        return FileResponses.inline(vehicles.documentContent(me, admin, vehicleId, documentId));
    }
}
