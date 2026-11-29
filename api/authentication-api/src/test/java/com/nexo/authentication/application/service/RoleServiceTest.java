package com.nexo.authentication.application.service;

import com.nexo.authentication.application.mapper.RoleMapper;
import com.nexo.authentication.domain.dto.response.RoleResponse;
import com.nexo.authentication.domain.entity.Role;
import com.nexo.authentication.infrastructure.repository.RoleRepository;
import com.nexo.authentication.support.TestIds;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mapstruct.factory.Mappers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Sort;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RoleServiceTest {

    @Mock private RoleRepository roleRepository;

    @Test
    @DisplayName("list returns every role sorted by name")
    void listReturnsAllRolesByName() {
        Role admin = TestIds.withRandomId(Role.create("ADMIN", "Full unrestricted access", Set.of()));
        Role user = TestIds.withRandomId(Role.create("USER", "Standard authenticated user", Set.of()));
        when(roleRepository.findAll(Sort.by("name"))).thenReturn(List.of(admin, user));

        List<RoleResponse> roles = new RoleService(roleRepository, Mappers.getMapper(RoleMapper.class)).list();

        assertThat(roles).extracting(RoleResponse::name).containsExactly("ADMIN", "USER");
        assertThat(roles.get(0).id()).isEqualTo(admin.getId());
    }
}
