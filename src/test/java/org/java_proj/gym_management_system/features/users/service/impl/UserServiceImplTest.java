package org.java_proj.gym_management_system.features.users.service.impl;

import org.java_proj.gym_management_system.common.constant.Status;
import org.java_proj.gym_management_system.common.util.ServerUtil;
import org.java_proj.gym_management_system.config.exceptions.EntityCreationException;
import org.java_proj.gym_management_system.config.response.dto.ApiResponse;
import org.java_proj.gym_management_system.features.userDetailInfo.repository.UserDetailInfoRepository;
import org.java_proj.gym_management_system.features.users.dto.request.UserCreateRequest;
import org.java_proj.gym_management_system.features.users.dto.response.UserResponseDto;
import org.java_proj.gym_management_system.features.users.repository.ProfileRepository;
import org.java_proj.gym_management_system.features.users.repository.RoleRepository;
import org.java_proj.gym_management_system.features.users.repository.UserRepository;
import org.java_proj.gym_management_system.features.users.repository.UserTokenRepository;
import org.java_proj.gym_management_system.model.Profile;
import org.java_proj.gym_management_system.model.Role;
import org.java_proj.gym_management_system.model.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.modelmapper.ModelMapper;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class UserServiceImplTest {

    @Mock
    private UserRepository userRepository;
    @Mock
    private ProfileRepository profileRepository;
    @Mock
    private RoleRepository roleRepository;
    @Mock
    private UserDetailInfoRepository userDetailInfoRepository;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private ServerUtil serverUtil;
    @Mock
    private UserTokenRepository userTokenRepository;

    private UserServiceImpl userService;

    @BeforeEach
    void setUp() {
        userService = new UserServiceImpl(
                userRepository,
                profileRepository,
                roleRepository,
                userDetailInfoRepository,
                new ModelMapper(),
                passwordEncoder,
                serverUtil,
                userTokenRepository
        );
    }

    @Test
    void createUser_memberWithoutOtp_createsActiveAccount() {
        Role memberRole = new Role("MEMBER");
        when(roleRepository.findByName("MEMBER")).thenReturn(Optional.of(memberRole));
        when(userRepository.findByEmail("member@example.com")).thenReturn(Optional.empty());
        when(passwordEncoder.encode("Pass@123")).thenReturn("encoded");
        when(userRepository.save(any(User.class))).thenAnswer(inv -> {
            User saved = inv.getArgument(0);
            saved.setId(10L);
            return saved;
        });

        UserCreateRequest req = new UserCreateRequest();
        req.setEmail("member@example.com");
        req.setPassword("Pass@123");
        req.setRole("member");

        ApiResponse response = userService.createUser(req);

        assertEquals(1, response.getSuccess());
        assertEquals(201, response.getCode());
        @SuppressWarnings("unchecked")
        Map<String, Object> data = (Map<String, Object>) response.getData();
        UserResponseDto dto = (UserResponseDto) data.get("currentUser");
        assertEquals(10L, dto.getId());
        assertEquals("MEMBER", dto.getRoleName());
        assertEquals("ACTIVE", dto.getStatus());
    }

    @Test
    void createUser_trainer_createsPendingAccount() {
        Role trainerRole = new Role("TRAINER");
        when(roleRepository.findByName("TRAINER")).thenReturn(Optional.of(trainerRole));
        when(userRepository.findByEmail("trainer@example.com")).thenReturn(Optional.empty());
        when(passwordEncoder.encode("Pass@123")).thenReturn("encoded");
        when(userRepository.save(any(User.class))).thenAnswer(inv -> {
            User saved = inv.getArgument(0);
            saved.setId(11L);
            return saved;
        });

        UserCreateRequest req = new UserCreateRequest();
        req.setEmail("trainer@example.com");
        req.setPassword("Pass@123");
        req.setRole("trainer");

        ApiResponse response = userService.createUser(req);

        assertEquals(201, response.getCode());
        @SuppressWarnings("unchecked")
        Map<String, Object> data = (Map<String, Object>) response.getData();
        UserResponseDto dto = (UserResponseDto) data.get("currentUser");
        assertEquals("TRAINER", dto.getRoleName());
        assertEquals("PENDING", dto.getStatus());
    }

    @Test
    void createUser_adminRole_rejected() {
        UserCreateRequest req = new UserCreateRequest();
        req.setEmail("admin2@example.com");
        req.setPassword("Pass@123");
        req.setRole("ADMIN");

        assertThrows(IllegalArgumentException.class, () -> userService.createUser(req));
        verify(userRepository, never()).save(any());
    }

    @Test
    void createUser_completedAccount_throwsDuplicate() {
        Role memberRole = new Role("MEMBER");
        User existing = new User();
        existing.setId(5L);
        existing.setRole(memberRole);

        when(roleRepository.findByName("MEMBER")).thenReturn(Optional.of(memberRole));
        when(userRepository.findByEmail("taken@example.com")).thenReturn(Optional.of(existing));
        when(profileRepository.findByUser_Id(5L)).thenReturn(Optional.of(new Profile()));
        when(userDetailInfoRepository.existsByUserIdAndStatus(5L, Status.ACTIVE)).thenReturn(true);

        UserCreateRequest req = new UserCreateRequest();
        req.setEmail("taken@example.com");
        req.setPassword("Pass@123");
        req.setRole("MEMBER");

        assertThrows(EntityCreationException.class, () -> userService.createUser(req));
        verify(userRepository, never()).save(any());
    }

    @Test
    void createUser_unfinishedAccount_resumesExistingUser() {
        Role memberRole = new Role("MEMBER");
        User existing = new User();
        existing.setId(7L);
        existing.setEmail("resume@example.com");
        existing.setRole(memberRole);

        when(roleRepository.findByName("MEMBER")).thenReturn(Optional.of(memberRole));
        when(userRepository.findByEmail("resume@example.com")).thenReturn(Optional.of(existing));
        when(profileRepository.findByUser_Id(7L)).thenReturn(Optional.empty());
        when(passwordEncoder.encode("NewPass@123")).thenReturn("newEncoded");
        when(userRepository.save(existing)).thenReturn(existing);

        UserCreateRequest req = new UserCreateRequest();
        req.setEmail("resume@example.com");
        req.setPassword("NewPass@123");
        req.setRole("MEMBER");

        ApiResponse response = userService.createUser(req);
        assertEquals(201, response.getCode());
        assertEquals("newEncoded", existing.getPassword());
    }
}
