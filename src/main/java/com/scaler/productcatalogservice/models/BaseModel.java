package com.scaler.productcatalogservice.models;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.annotations.UuidGenerator;
import org.springframework.web.bind.annotation.GetMapping;

import java.util.Date;
import java.util.UUID;

@Getter
@Setter
@MappedSuperclass
public abstract class BaseModel {
    @Id
    @GeneratedValue
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;
    @CreationTimestamp
    private Date createdAt;
    @UpdateTimestamp
    private Date lastUpdatedAt;
    @Enumerated(EnumType.STRING)
    private State state; // Enum: ACTIVE (0), INACTIVE(1)
}

// ORDINAL(default) vs STRING

// Problem 1:
// Our id is a counter - We have problem if 2 dbs or 2 services are created
// - can't rely on any of them to increment the counter of id
// Problem 2:
// Anyone can guess our product ids and competetion can guess the total products we have
// products/5, products/6
// Orders - orders/10000


// We want an ID which each service can create without a central server
// UUID - Universal UNique Identifier - 16bytes - 32 characters - 8-4-4-4-12
// Example - af884daa-d363-11f1-96cd-6f959c4fb6a6
// to get to 50% chance of a one number clashing you need to create 2.7 quintillion. 1 billion ids/ secs - 86 years

// (p1) 0, 1,2,3,4,5,6 | (p2) 7,8,9,10,11,12, 13 | (p3)
// (p1) 4, 6, 8, 10  | (p2) 12, 13,30, 50

// Break till 8:12 AM

// Backup of your DB - mysqldump -u root -p productcatalogservice > backup-before-uuid.sql

// Backup of your DB schema only
// mysqldump -u root -p --no-data --compact --skip-add-drop-table productcatalogservice > src/main/resources/db/migration/V1__baseline.sql