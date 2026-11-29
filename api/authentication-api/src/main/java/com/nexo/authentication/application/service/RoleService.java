package com.nexo.authentication.application.service;

import com.nexo.authentication.application.mapper.RoleMapper;
import com.nexo.authentication.domain.dto.response.RoleResponse;
import com.nexo.authentication.infrastructure.repository.RoleRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class RoleService {

    private final RoleRepository roleRepository;
    private final RoleMapper roleMapper;

    @Transactional(readOnly = true)
    public List<RoleResponse> list() {
        return roleMapper.toResponseList(roleRepository.findAll(Sort.by("name")));
    }
}
