package org.java_proj.gym_management_system.home.service.impl;

import lombok.RequiredArgsConstructor;
import org.java_proj.gym_management_system.common.constant.Status;
import org.java_proj.gym_management_system.features.feedback.repository.FeedbackRepository;
import org.java_proj.gym_management_system.features.managePackage.repository.GymPackageRepository;
import org.java_proj.gym_management_system.features.users.repository.UserRepository;
import org.java_proj.gym_management_system.home.service.HomeService;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class HomeServiceImpl implements HomeService {
    private final UserRepository userRepository;
    private final GymPackageRepository gymPackageRepository;
    private final FeedbackRepository feedbackRepository;

    @Override
    public int totalMembers(String role) {
        return userRepository.countByRole_NameAndStatus(role, Status.ACTIVE);
    }

    @Override
    public int totalPackageCount() {
        return Math.toIntExact(gymPackageRepository.count());
    }

    @Override
    public int totalReviewCount() {
        return Math.toIntExact(feedbackRepository.count());
    }
}
