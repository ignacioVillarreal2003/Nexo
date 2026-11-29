package com.nexo.notification.application.service;

import com.nexo.notification.domain.entity.NotificationCategoryView;
import com.nexo.notification.domain.exception.ResourceNotFoundException;
import com.nexo.notification.infrastructure.config.CacheNames;
import com.nexo.notification.infrastructure.repository.NotificationCategoryRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class NotificationCategoryService {

    private final NotificationCategoryRepository categoryRepository;

    @Transactional(readOnly = true)
    @Cacheable(CacheNames.NOTIFICATION_CATEGORIES)
    public List<NotificationCategoryView> findAll() {
        return categoryRepository.findAll().stream()
                .map(NotificationCategoryView::from)
                .collect(Collectors.toCollection(ArrayList::new));
    }

    @Transactional(readOnly = true)
    @Cacheable(cacheNames = CacheNames.NOTIFICATION_CATEGORIES, key = "#code")
    public NotificationCategoryView findByCode(String code) {
        return categoryRepository.findById(code)
                .map(NotificationCategoryView::from)
                .orElseThrow(() -> new ResourceNotFoundException("Notification category", code));
    }
}
