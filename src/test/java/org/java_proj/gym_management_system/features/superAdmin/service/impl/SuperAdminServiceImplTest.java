package org.java_proj.gym_management_system.features.superAdmin.service.impl;

import org.java_proj.gym_management_system.common.constant.Status;
import org.java_proj.gym_management_system.common.util.ServerUtil;
import org.java_proj.gym_management_system.config.response.dto.ApiResponse;
import org.java_proj.gym_management_system.config.response.dto.PaginatedApiResponse;
import org.java_proj.gym_management_system.features.bookPackage.repository.BookPackageRepository;
import org.java_proj.gym_management_system.features.superAdmin.dto.response.SuperAdminDashBoardResponse;
import org.java_proj.gym_management_system.features.users.repository.UserRepository;
import org.java_proj.gym_management_system.model.Profile;
import org.java_proj.gym_management_system.model.Role;
import org.java_proj.gym_management_system.model.User;
import org.java_proj.gym_management_system.model.UserDetailInfo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.modelmapper.ModelMapper;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SuperAdminServiceImplTest {

    @Mock
    private UserRepository userRepository;
    @Mock
    private BookPackageRepository bookPackageRepository;
    @Mock
    private ServerUtil serverUtil;

    private SuperAdminServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new SuperAdminServiceImpl(userRepository, new ModelMapper(), bookPackageRepository, serverUtil);
    }

    @Test
    void getAllUsersPaginated_normalizesLowercaseRoleAndStatus() {
        Role trainerRole = new Role("TRAINER");
        Profile profile = new Profile();
        profile.setName("Ye Nanda Htet");
        profile.setPhone("09972637651");
        UserDetailInfo detail = new UserDetailInfo();
        detail.setExperience("5-plus-years");

        User trainer = new User();
        trainer.setId(632L);
        trainer.setEmail("forgotmenot44@gmail.com");
        trainer.setRole(trainerRole);
        trainer.setStatus(Status.PENDING);
        trainer.setProfile(profile);
        trainer.setUserDetailInfo(detail);

        Pageable pageable = PageRequest.of(0, 20);
        Page<User> page = new PageImpl<>(List.of(trainer), pageable, 1);
        when(userRepository.findUsersWithFilters(eq(null), eq("TRAINER"), eq(Status.PENDING), eq(pageable)))
                .thenReturn(page);

        PaginatedApiResponse<SuperAdminDashBoardResponse> response =
                service.getAllUsersPaginated(null, "trainer", "pending", pageable);

        assertEquals(1, response.getData().size());
        assertEquals("Ye Nanda Htet", response.getData().get(0).getName());
        assertEquals(Status.PENDING, response.getData().get(0).getStatus());
        verify(userRepository).findUsersWithFilters(null, "TRAINER", Status.PENDING, pageable);
    }

    @Test
    void acceptTrainer_activatesPendingTrainerAndFallsBackToEmailWhenProfileMissing() {
        User trainer = new User();
        trainer.setId(632L);
        trainer.setEmail("forgotmenot44@gmail.com");
        trainer.setStatus(Status.PENDING);

        when(userRepository.findByIdAndStatus(632L, Status.PENDING)).thenReturn(Optional.of(trainer));

        ApiResponse response = service.acceptTrainer(632L);

        assertEquals(1, response.getSuccess());
        assertEquals(Status.ACTIVE, trainer.getStatus());
        verify(userRepository).save(trainer);
        verify(serverUtil).sendTrainerAcceptEmail("forgotmenot44@gmail.com", "forgotmenot44@gmail.com");
    }
}
