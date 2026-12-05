package com.carpooling.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.UUID;

@Entity
@Table(name = "trip_stops")
public class TripStop {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "trip_id", nullable = false)
    private UUID tripId;

    @Column(nullable = false)
    private short seq;

    @Column(nullable = false, length = 300)
    private String address;

    @Column(nullable = false)
    private double lat;

    @Column(nullable = false)
    private double lng;

    protected TripStop() {
    }

    public TripStop(UUID tripId, short seq, String address, double lat, double lng) {
        this.tripId = tripId;
        this.seq = seq;
        this.address = address;
        this.lat = lat;
        this.lng = lng;
    }

    public UUID getId() { return id; }
    public UUID getTripId() { return tripId; }
    public short getSeq() { return seq; }
    public String getAddress() { return address; }
    public double getLat() { return lat; }
    public double getLng() { return lng; }
}
