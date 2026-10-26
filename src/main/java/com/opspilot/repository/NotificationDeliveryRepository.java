package com.opspilot.repository;import com.opspilot.model.NotificationDelivery;import org.springframework.data.jpa.repository.JpaRepository;import java.util.*;
public interface NotificationDeliveryRepository extends JpaRepository<NotificationDelivery,UUID>{Optional<NotificationDelivery>findByIdempotencyKey(String key);}
