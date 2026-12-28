-- 체크인 인정 반경을 모든 체육관 500m로 고정한다 (신청자가 정하지 않음, GymService.AUTH_RADIUS_M)
UPDATE gyms SET auth_radius_m = 500;
