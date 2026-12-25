package org.java_proj.gym_management_system.features.superAdmin.service.impl;

import lombok.RequiredArgsConstructor;
import org.java_proj.gym_management_system.common.constant.MemberStatus;
import org.java_proj.gym_management_system.common.constant.Status;
import org.java_proj.gym_management_system.common.util.ServerUtil;
import org.java_proj.gym_management_system.config.exceptions.BadRequestException;
import org.java_proj.gym_management_system.config.exceptions.EntityNotFoundException;
import org.java_proj.gym_management_system.config.response.dto.ApiResponse;
import org.java_proj.gym_management_system.config.response.dto.PaginatedApiResponse;
import org.java_proj.gym_management_system.config.response.dto.PaginationMeta;
import org.java_proj.gym_management_system.features.bookPackage.repository.BookPackageRepository;
import org.java_proj.gym_management_system.features.superAdmin.dto.request.RejectBookingRequest;
import org.java_proj.gym_management_system.features.superAdmin.dto.response.*;
import org.java_proj.gym_management_system.features.superAdmin.service.SuperAdminService;
import org.java_proj.gym_management_system.features.users.repository.UserRepository;
import org.java_proj.gym_management_system.model.*;
import org.modelmapper.ModelMapper;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.java_proj.gym_management_system.features.superAdmin.dto.response.TrainerResponseDto;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class SuperAdminServiceImpl implements SuperAdminService {
    private final UserRepository userRepository;
    private final ModelMapper modelMapper;
    private final BookPackageRepository bookPackageRepository;
    private final ServerUtil serverUtil;


    @Override
    public ApiResponse deleteById(Long id) {

        User user = userRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("User id " + id + " is not Found"));

        int page = 0;
        int size = 20;
        Pageable pageable = PageRequest.of(page, size);
        Page<Booking> bookings = bookPackageRepository.findByUserId(id, pageable);

        if(bookings.getTotalElements() != 0) {
            throw new BadRequestException("Member with booking can't be deleted");
        }

        if(userRepository.existsByIdAndRole_NameAndStatus(id, "TRAINER", Status.ACTIVE)) {
            throw new BadRequestException("Active trainer can't be deleted");
        }

        this.userRepository.delete(user);


        return ApiResponse.builder().success(1).code(HttpStatus.OK.value())
                .message("User is successfully deleted").build();
    }


    @Override
    @Transactional(readOnly = true)
    public PaginatedApiResponse<SuperAdminDashBoardResponse> getAllUsersPaginated(
            String keyword, String role, String status, Pageable pageable)  {

        // Roles in PostgreSQL are stored uppercase (MEMBER, TRAINER, ADMIN).
        String dbRole = (role != null && !role.isBlank()) ? role.trim().toUpperCase(Locale.ROOT) : null;

        // Convert status string to enum if provided
        Status dbStatus = null;
        if (status != null && !status.isBlank()) {
            try {
                dbStatus = Status.valueOf(status.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                // Handle invalid status value
            }
        }

        // Use a custom repository method that supports filtering
        Page<User> profilePage = userRepository.findUsersWithFilters(keyword, dbRole, dbStatus, pageable);

        List<SuperAdminDashBoardResponse> userResponses = profilePage.getContent().stream()
                .filter(user -> user.getProfile() != null)
                .map(user -> SuperAdminDashBoardResponse.builder()
                        .id(user.getId())
                        .name((user.getProfile() != null ? user.getProfile().getName() : null))
                        .email(user.getEmail())
                        .phone((user.getProfile() != null ? user.getProfile().getPhone() : null))
                        .address((user.getProfile() != null ? user.getProfile().getAddress() : null))
                        .role(user.getRole().getName()) // Add role to response
                        .nrc((user.getProfile() != null ? user.getProfile().getNrc() : null))
                        .dob(String.valueOf((user.getProfile() != null ? user.getProfile().getDob() : null)))
                        .gender((user.getProfile() != null ? user.getProfile().getGender() : null))
                        .weight((user.getUserDetailInfo() != null ? user.getUserDetailInfo().getWeight() : null))
                        .height((user.getUserDetailInfo() != null ? user.getUserDetailInfo().getHeight() : null))
                        .goal((user.getUserDetailInfo() != null ? user.getUserDetailInfo().getGoal() : null))
                        .specialization((user.getUserDetailInfo() != null ? user.getUserDetailInfo().getSpecialization() : null))
                        .experience((user.getUserDetailInfo() != null ? user.getUserDetailInfo().getExperience() : null))
                        .avatarUrl((user.getProfile() != null ? user.getProfile().getProfilePic() : null))
                        .status(user.getStatus())
                        .build()
                ).toList();

        PaginationMeta meta = new PaginationMeta();
        meta.setTotalItems(profilePage.getTotalElements());
        meta.setTotalPages(profilePage.getTotalPages());
        meta.setCurrentPage(pageable.getPageNumber() + 1);

        return PaginatedApiResponse.<SuperAdminDashBoardResponse>builder()
                .success(1)
                .code(HttpStatus.OK.value())
                .message("Fetched successfully")
                .meta(meta)
                .data(userResponses)
                .build();
    }

    @Override
    @Transactional // open-in-view is off: the email below reads lazy package/trainer data
    public ApiResponse acceptBooking(Long bookingId) {
        Booking booking = (Booking) this.bookPackageRepository.findByIdAndMemberStatus(bookingId, MemberStatus.PENDING)
                .orElseThrow(() -> new EntityNotFoundException("No pending booking package found with id "+ bookingId));

        booking.setUpdatedAt(LocalDateTime.now());
        booking.setMemberStatus(MemberStatus.ACTIVE);
        this.bookPackageRepository.save(booking);

        AcceptedBookingResponse dto =  new AcceptedBookingResponse();
        dto.setBookingId(booking.getId());
        dto.setMemberId(booking.getUser().getId());
        dto.setMemberStatus(booking.getMemberStatus());
        dto.setGymPackageId(booking.getGymPackage().getId());
        dto.setGymPackageName(booking.getGymPackage().getName());
        dto.setDescription(booking.getGymPackage().getDescription());

        String email = booking.getUser().getEmail();
        String packageName = booking.getGymPackage().getName();
        String startDate = booking.getGymPackage().getStartDate().toString();   // assuming you store this
        String duration = booking.getGymPackage().getDuration();
        String trainerName = java.util.Optional.ofNullable(booking.getGymPackage().getAssignedGymPackage())
                .map(AssignedGymPackage::getTrainer)
                .map(User::getProfile)
                .map(Profile::getName)
                .orElse(null);


        serverUtil.sendBookingAcceptEmail(email, packageName, startDate, duration, trainerName);

        return ApiResponse.builder().success(1).code(HttpStatus.OK.value())
                .data(Map.of("AcceptedBookingResponse", dto))
                .message("Booking package accepted.").build();

    }

    @Transactional
    @Override
    public ApiResponse rejectBooking(Long bookingId, RejectBookingRequest request) {
        Booking booking = bookPackageRepository.findById(bookingId)
                .orElseThrow(() -> new EntityNotFoundException("Booking not found"));

        // Keep the record as CANCELLED instead of deleting it (booking history).
        booking.setMemberStatus(MemberStatus.CANCELLED);
        bookPackageRepository.save(booking);

        serverUtil.sendBookingRejectEmail(
                request.getEmail(),
                request.getPackageName(),
                request.getName()
        );

        return ApiResponse.builder()
                .success(1)
                .code(HttpStatus.OK.value())
                .message("Booking rejected successfully and email sent")
                .build();
    }


    @Override
    public PaginatedApiResponse<BookingDetailResponse> getAllBookings(
            String keyword, Long memberId, Long packageId, MemberStatus memberStatus, Pageable pageable) {

        Page<BookingDetailResponse> page = bookPackageRepository
                .findPendingBookingsWithDetails(memberStatus, keyword, memberId, packageId, pageable);

        PaginationMeta meta = new PaginationMeta();
        meta.setTotalItems(page.getTotalElements());
        meta.setTotalPages(page.getTotalPages());
        meta.setCurrentPage(pageable.getPageNumber() + 1);

        return PaginatedApiResponse.<BookingDetailResponse>builder()
                .success(1)
                .code(HttpStatus.OK.value())
                .message("Pending bookings fetched successfully")
                .meta(meta)
                .data(page.getContent())
                .build();
    }

    @Override
    @Transactional
    public ApiResponse changeTrainerStatus(Long trainerId, String trainerStatus) {
        User trainer = this.userRepository.findById(trainerId)
                .orElseThrow(() -> new EntityNotFoundException("No trainer not found with id "+ trainerId));


        if(Objects.equals(trainerStatus, "ACTIVE")) {
            trainer.setStatus(Status.ACTIVE);
        } else {
            trainer.setStatus(Status.INACTIVE);
        }
        trainer.setUpdatedAt(LocalDateTime.now());
        this.userRepository.save(trainer);

        MangeUserResponseDto dto = new MangeUserResponseDto();
        dto.setTrainerId(trainer.getId());
        dto.setTrainerName((trainer.getProfile() != null ? trainer.getProfile().getName() : null));
        dto.setTrainerStatus(trainer.getStatus());
        dto.setAcceptedTime(trainer.getUpdatedAt().toString());

        return ApiResponse.builder().success(1).code(HttpStatus.OK.value())
                .data(Map.of("AcceptedTrainerResponse", dto))
                .message("Trainer accepted successfully to use the gym management system.").build();
    }


    @Override
    @Transactional
    public ApiResponse acceptTrainer(Long trainerId) {
        User trainer = this.userRepository.findByIdAndStatus(trainerId, Status.PENDING)
                .orElseThrow(() -> new EntityNotFoundException("Pending trainer not found with id "+ trainerId));

        trainer.setStatus(Status.ACTIVE);
        userRepository.save(trainer);

        String name = (trainer.getProfile() != null && trainer.getProfile().getName() != null)
                ? trainer.getProfile().getName()
                : trainer.getEmail();

        serverUtil.sendTrainerAcceptEmail(trainer.getEmail(), name);

        return ApiResponse.builder().success(1).code(HttpStatus.OK.value())
                .message("Trainer accepted.").build();
    }

    @Override
    @Transactional
    public ApiResponse rejectTrainer(Long trainerId) {
        User trainer = userRepository.findById(trainerId)
                .orElseThrow(() -> new RuntimeException("Trainer not found"));

        trainer.setStatus(Status.INACTIVE);
        userRepository.save(trainer);
        String name = (trainer.getProfile() != null && trainer.getProfile().getName() != null)
                ? trainer.getProfile().getName()
                : trainer.getEmail();
        // send rejection email
        serverUtil.sendRejectEmail(trainer.getEmail(), name);

        return ApiResponse.builder()
                .success(1).code(HttpStatus.OK.value())
                .message("Trainer rejected successfully and email sent").build();
    }


    @Override
    @Transactional(readOnly = true)
    public PaginatedApiResponse<TrainerResponseDto> getAllTrainers(Pageable pageable) {
        Page<User> trainersPage = userRepository.findByRoleName("TRAINER", pageable);

        List<TrainerResponseDto> trainersDto = trainersPage.getContent().stream()
                .map(trainer -> {
                    TrainerResponseDto dto = modelMapper.map(trainer, TrainerResponseDto.class);
                    dto.setStatus(trainer.getStatus().toString());
                    dto.setName((trainer.getProfile() != null ? trainer.getProfile().getName() : null));
                    dto.setPhone((trainer.getProfile() != null ? trainer.getProfile().getPhone() : null));
                    dto.setExperience((trainer.getUserDetailInfo() != null ? trainer.getUserDetailInfo().getExperience() : null));
                    dto.setAvatarUrl((trainer.getProfile() != null ? trainer.getProfile().getProfilePic() : null));
                    return dto;
                })
                .collect(Collectors.toList());

        PaginationMeta meta = new PaginationMeta();
        meta.setTotalItems(trainersPage.getTotalElements());
        meta.setTotalPages(trainersPage.getTotalPages());
        meta.setCurrentPage(pageable.getPageNumber() + 1);

        return PaginatedApiResponse.<TrainerResponseDto>builder()
                .success(1)
                .code(HttpStatus.OK.value())
                .message("Trainers fetched successfully.")
                .meta(meta)
                .data(trainersDto)
                .build();
    }


    @Override
    @Transactional(readOnly = true)
    public PaginatedApiResponse<TrainerResponseDto> getAllActiveTrainers(Pageable pageable) {
        Page<User> trainersPage = userRepository.findByRoleAndStatus("TRAINER",Status.ACTIVE, pageable);

        List<TrainerResponseDto> trainersDto = trainersPage.getContent().stream()
                .map(trainer -> {
                    TrainerResponseDto dto = modelMapper.map(trainer, TrainerResponseDto.class);
                    dto.setStatus(trainer.getStatus().toString());
                    dto.setName((trainer.getProfile() != null ? trainer.getProfile().getName() : null));
                    dto.setPhone((trainer.getProfile() != null ? trainer.getProfile().getPhone() : null));
                    dto.setSpecialization((trainer.getUserDetailInfo() != null ? trainer.getUserDetailInfo().getSpecialization() : null));
                    dto.setAvatarUrl((trainer.getProfile() != null ? trainer.getProfile().getProfilePic() : null));
                    return dto;
                })
                .collect(Collectors.toList());

        PaginationMeta meta = new PaginationMeta();
        meta.setTotalItems(trainersPage.getTotalElements());
        meta.setTotalPages(trainersPage.getTotalPages());
        meta.setCurrentPage(pageable.getPageNumber() + 1);

        return PaginatedApiResponse.<TrainerResponseDto>builder()
                .success(1)
                .code(HttpStatus.OK.value())
                .message("Active trainers fetched successfully.")
                .meta(meta)
                .data(trainersDto)
                .build();
    }

    @Transactional(readOnly = true)
    @Override
    public PaginatedApiResponse<AvailableTrainersResponse> getAllAvailableTrainers(Pageable pageable) {
        Page<User> trainers = userRepository.findAvailableTrainers(2, Status.ACTIVE,pageable);
        List<AvailableTrainersResponse> availableTrainersResponses =  trainers.stream().map(user -> {
            AvailableTrainersResponse dto = new AvailableTrainersResponse();
            dto.setId(user.getId());
            dto.setName(user.getProfile() != null ? user.getProfile().getName() : null);
            dto.setEmail(user.getEmail());
            dto.setPhone(user.getProfile() != null ? user.getProfile().getPhone() : null);
            dto.setSpecialization(user.getUserDetailInfo() != null ? user.getUserDetailInfo().getSpecialization() : null);
            dto.setExperience(user.getUserDetailInfo() != null ? user.getUserDetailInfo().getExperience() : null);
            dto.setRating(user.getReceivedFeedback().size());

            // ✅ Total Clients Calculation
            Set<Long> clientIds = user.getAssignedGymPackages().stream()
                    .flatMap(agp -> agp.getGymPackage().getBooking().stream())
                    .map(Booking::getUser)
                    .map(User::getId)
                    .collect(Collectors.toSet());

            dto.setTotalClients(clientIds.size());

            dto.setStatus(user.getStatus());
            dto.setPackages(user.getAssignedGymPackages().stream()
                    .map(AssignedGymPackage::getGymPackage)
                    .map(pkg -> {
                        GymPackageResponse gpDto = new GymPackageResponse();
                        gpDto.setId(pkg.getId());
                        gpDto.setName(pkg.getName());
                        gpDto.setPrice(pkg.getPrice());
                        gpDto.setType(pkg.getGymPackageType().name());
                        gpDto.setDescription(pkg.getDescription());
                        return gpDto;
                    })
                    .collect(Collectors.toList()));


            return dto;
        }).collect(Collectors.toList());

        PaginationMeta meta = new PaginationMeta();
        meta.setTotalItems(trainers.getTotalElements());
        meta.setTotalPages(trainers.getTotalPages());
        meta.setCurrentPage(pageable.getPageNumber() + 1);

        return PaginatedApiResponse.<AvailableTrainersResponse>builder()
                .success(1)
                .code(HttpStatus.OK.value())
                .message("Active trainers fetched successfully.")
                .meta(meta)
                .data(availableTrainersResponses)
                .build();
    }

    @Override
    public PaginatedApiResponse<SuperAdminDashBoardResponse> getBookedUsers(Pageable pageable) {
        Page<Object[]> bookedUsersPage = bookPackageRepository.findBookedUsersWithStatus(pageable);

        List<SuperAdminDashBoardResponse> userResponses = bookedUsersPage.getContent().stream()
                .map(row -> {
                    User user = (User) row[0];
                    MemberStatus memberStatus = (MemberStatus) row[1];
                    String packageName = (String) row[2];

                    return SuperAdminDashBoardResponse.builder()
                            .id(user.getId())
                            .name(user.getProfile() != null ? user.getProfile().getName() : null)
                            .email(user.getEmail())
                            .phone(user.getProfile() != null ? user.getProfile().getPhone() : null)
                            .address(user.getProfile() != null ? user.getProfile().getAddress() : null)
                            .role(user.getRole() != null ? user.getRole().getName() : null)
                            .status(user.getStatus())
                            .memberStatus(memberStatus) // <-- include it in response
                            .packageName(packageName)
                            .build();
                })
                .collect(Collectors.toList());

        PaginationMeta meta = new PaginationMeta();
        meta.setTotalItems(bookedUsersPage.getTotalElements());
        meta.setTotalPages(bookedUsersPage.getTotalPages());
        meta.setCurrentPage(pageable.getPageNumber() + 1);

        return PaginatedApiResponse.<SuperAdminDashBoardResponse>builder()
                .success(1)
                .code(HttpStatus.OK.value())
                .message("Booked users fetched successfully")
                .meta(meta)
                .data(userResponses)
                .build();
    }

}

