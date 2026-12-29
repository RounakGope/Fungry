package com.fung.fungry.Model;

import com.fung.fungry.Enums.OrderStatus;
import com.fung.fungry.Enums.PaymentMode;
import com.fung.fungry.Enums.PaymentStatus;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
//this is going to be in redis

@Entity
@Table(name = "orders")
@Getter
@Setter
@NoArgsConstructor
public class Order {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long orderId;
    @OneToMany(
            mappedBy = "order",
            fetch = FetchType.LAZY
            ,cascade=CascadeType.ALL
    )
    private List <OrderItem> orderItems=new ArrayList<>();

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id",nullable = false)
    private  User user;

    private Boolean deleted;
    @ManyToOne(fetch = FetchType.LAZY)
            @JoinColumn(name = "address_id",nullable = true)
   private Address address;
    private int expectedTimeInMinutes;
    @ManyToOne(fetch = FetchType.LAZY)
            @JoinColumn(name = "restaurant_id",nullable = false)
   private Restaurant restaurant;
    @Enumerated(EnumType.STRING)
            @Column(nullable = false)
    private OrderStatus status;
    @Column(name = "total_amt")
    private Long amount;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private PaymentStatus paymentStatus;

    @Enumerated(EnumType.STRING)
    private PaymentMode paymentMode;

    private String stripePaymentIntentId;
    private String paymentIdempotencyKey;
    private Integer paymentAttempt = 0;


    @OneToMany(fetch = FetchType.LAZY,mappedBy = "order")
    private List<Payment> payments;

    @CreationTimestamp
    private LocalDateTime createdAt;
}
