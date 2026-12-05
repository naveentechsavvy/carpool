package com.carpooling.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/** A repeat ride: the same trip on chosen weekdays, created day by day from {@link #template}. */
@Entity
@Table(name = "trip_series")
public class TripSeries {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "driver_id", nullable = false)
    private UUID driverId;

    /** The trip request as JSON (route, vehicle, seats, price, preferences); departure is set per day. */
    @Column(nullable = false, columnDefinition = "text")
    private String template;

    /** Local time of day, as minutes after midnight (stored as a plain number: no time-zone shifts). */
    @Column(name = "departure_minute", nullable = false)
    private short departureMinute;

    @Column(nullable = false, length = 40)
    private String timezone = "Asia/Kolkata";

    @Column(name = "days_mask", nullable = false)
    private short daysMask;

    @Column(name = "start_date", nullable = false)
    private LocalDate startDate;

    @Column(name = "end_date", nullable = false)
    private LocalDate endDate;

    @Column(name = "generated_until")
    private LocalDate generatedUntil;

    @Column(nullable = false)
    private boolean active = true;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected TripSeries() {
    }

    public TripSeries(UUID driverId) {
        this.driverId = driverId;
    }

    /** ISO weekdays (1 = Monday ... 7 = Sunday) to a bit mask (bit 0 = Monday). */
    public static short mask(Collection<Integer> isoDays) {
        int m = 0;
        for (Integer d : isoDays) {
            if (d != null && d >= 1 && d <= 7) {
                m |= 1 << (d - 1);
            }
        }
        return (short) m;
    }

    public static List<Integer> days(short mask) {
        List<Integer> out = new ArrayList<>();
        for (int d = 1; d <= 7; d++) {
            if ((mask & (1 << (d - 1))) != 0) {
                out.add(d);
            }
        }
        return out;
    }

    public boolean runsOn(DayOfWeek day) {
        return (daysMask & (1 << (day.getValue() - 1))) != 0;
    }

    public UUID getId() { return id; }
    public UUID getDriverId() { return driverId; }
    public String getTemplate() { return template; }
    public void setTemplate(String v) { this.template = v; }
    public LocalTime getDepartureTime() { return LocalTime.ofSecondOfDay(departureMinute * 60L); }
    public void setDepartureTime(LocalTime v) { this.departureMinute = (short) (v.getHour() * 60 + v.getMinute()); }
    public String getTimezone() { return timezone; }
    public void setTimezone(String v) { this.timezone = v; }
    public short getDaysMask() { return daysMask; }
    public void setDaysMask(short v) { this.daysMask = v; }
    public LocalDate getStartDate() { return startDate; }
    public void setStartDate(LocalDate v) { this.startDate = v; }
    public LocalDate getEndDate() { return endDate; }
    public void setEndDate(LocalDate v) { this.endDate = v; }
    public LocalDate getGeneratedUntil() { return generatedUntil; }
    public void setGeneratedUntil(LocalDate v) { this.generatedUntil = v; }
    public boolean isActive() { return active; }
    public void setActive(boolean v) { this.active = v; }
    public Instant getCreatedAt() { return createdAt; }
}
