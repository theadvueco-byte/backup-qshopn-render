package com.synix.uwait_backend.model.supports;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

@Entity
@Table(name = "contact_queries")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ContactQuery {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 30)
    private String phone;

    @Column(length = 500)
    private String message;

    @Column(nullable = false, length = 20)
    @Builder.Default
    private String status = "NEW";

    @Column(nullable = false)
    private LocalDateTime createdAt;
}

