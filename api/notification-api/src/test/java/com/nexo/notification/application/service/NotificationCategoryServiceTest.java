package com.nexo.notification.application.service;

import com.nexo.notification.domain.entity.NotificationCategory;
import com.nexo.notification.domain.entity.NotificationCategoryView;
import com.nexo.notification.domain.exception.ResourceNotFoundException;
import com.nexo.notification.infrastructure.repository.NotificationCategoryRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class NotificationCategoryServiceTest {

    @Mock
    private NotificationCategoryRepository categoryRepository;

    @InjectMocks
    private NotificationCategoryService categoryService;

    @Test
    void findByCodeThrowsWhenMissing() {
        when(categoryRepository.findById("UNKNOWN")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> categoryService.findByCode("UNKNOWN"))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void findByCodeReturnsACacheableView() {
        when(categoryRepository.findById("SYSTEM")).thenReturn(Optional.of(
                NotificationCategory.create("SYSTEM", "System", "Platform notices", false)));

        assertThat(categoryService.findByCode("SYSTEM"))
                .isEqualTo(new NotificationCategoryView("SYSTEM", "System", "Platform notices", false));
    }

    @Test
    void theMandatoryFlagIsCarriedOnTheView() {
        when(categoryRepository.findById("AUTHENTICATION_SECURITY")).thenReturn(Optional.of(
                NotificationCategory.create("AUTHENTICATION_SECURITY", "Security", null, true)));

        assertThat(categoryService.findByCode("AUTHENTICATION_SECURITY").mandatory()).isTrue();
    }

    @Test
    void findAllReturnsEveryCategory() {
        when(categoryRepository.findAll()).thenReturn(List.of(
                NotificationCategory.create("SYSTEM", "System", null, false),
                NotificationCategory.create("AUTHENTICATION_SECURITY", "Security", null, true)));

        assertThat(categoryService.findAll()).extracting(NotificationCategoryView::code)
                .containsExactly("SYSTEM", "AUTHENTICATION_SECURITY");
    }
}
