package com.moxi.app.controller;

import com.moxi.account.entity.MemberCard;
import com.moxi.account.entity.MemberLevel;
import com.moxi.account.service.MemberCardService;
import com.moxi.account.service.MemberLevelService;
import com.moxi.account.service.PointsService;
import com.moxi.appointment.entity.Appointment;
import com.moxi.appointment.service.AppointmentService;
import com.moxi.common.BusinessException;
import com.moxi.common.ErrorCode;
import com.moxi.common.Result;
import com.moxi.member.entity.Member;
import com.moxi.member.service.MemberService;
import com.moxi.message.service.NoticeService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 小程序首页。
 *
 * <p>首页要同时显示等级、积分、卡数、未读数、下次预约——分开调五个接口的话，
 * 首屏会闪五次。这里一次聚合成一个响应，字段都算好，前端直接渲染。
 */
@RestController
@RequestMapping("/app/home")
public class AppHomeController {

    private final MemberService memberService;
    private final MemberLevelService memberLevelService;
    private final MemberCardService memberCardService;
    private final PointsService pointsService;
    private final NoticeService noticeService;
    private final AppointmentService appointmentService;

    public AppHomeController(MemberService memberService,
                             MemberLevelService memberLevelService,
                             MemberCardService memberCardService,
                             PointsService pointsService,
                             NoticeService noticeService,
                             AppointmentService appointmentService) {
        this.memberService = memberService;
        this.memberLevelService = memberLevelService;
        this.memberCardService = memberCardService;
        this.pointsService = pointsService;
        this.noticeService = noticeService;
        this.appointmentService = appointmentService;
    }

    @GetMapping
    public Result<Map<String, Object>> home(@AuthenticationPrincipal Long memberId) {
        Member member = memberService.findById(memberId);
        if (member == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "会员不存在");
        }

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("memberId", member.getId());
        data.put("phone", member.getPhone());
        data.put("points", member.getPoints() == null ? 0 : member.getPoints());

        // 等级：没设等级时按「普通会员」展示，不留空——首页上写「未评级」很奇怪
        MemberLevel level = memberLevelService.levelOf(memberId);
        Map<String, Object> levelView = new LinkedHashMap<>();
        if (level == null) {
            levelView.put("id", null);
            levelView.put("name", "普通会员");
            levelView.put("discountRate", BigDecimal.ONE);
        } else {
            levelView.put("id", level.getId());
            levelView.put("name", level.getName());
            levelView.put("discountRate", level.getDiscountRate());
        }
        data.put("level", levelView);

        // 卡包摘要：有效卡数、储值余额合计、次卡剩余次数合计
        List<MemberCard> cards = memberCardService.listByMember(memberId, 1);
        BigDecimal balance = BigDecimal.ZERO;
        int remainingTimes = 0;
        int storedCount = 0;
        int timesCount = 0;
        for (MemberCard c : cards) {
            if ("STORED".equals(c.getCardType())) {
                storedCount++;
                balance = balance.add(c.getBalance() == null ? BigDecimal.ZERO : c.getBalance());
            } else {
                timesCount++;
                remainingTimes += c.getRemainingTimes() == null ? 0 : c.getRemainingTimes();
            }
        }
        Map<String, Object> cardView = new LinkedHashMap<>();
        cardView.put("activeCount", cards.size());
        cardView.put("storedCount", storedCount);
        cardView.put("timesCount", timesCount);
        cardView.put("balance", balance);
        cardView.put("remainingTimes", remainingTimes);
        data.put("cards", cardView);

        data.put("unreadNotices", noticeService.countUnread(memberId));
        data.put("nextAppointment", nextAppointment(memberId));
        return Result.ok(data);
    }

    /**
     * 最近一条还没到店的预约。
     *
     * <p>已到店/已取消/爽约的不算——首页上挂一条上个月到过店的预约没有意义。
     * 日期已经过去的也不算：柜台有时忘了把状态推到「已到店」，那条记录会一直停在
     * 已确认，首页就会一直挂着一条昨天的「下次预约」。
     */
    private Appointment nextAppointment(Long memberId) {
        List<Appointment> list = appointmentService.listByMember(memberId);
        LocalDate today = LocalDate.now();
        Appointment next = null;
        for (Appointment a : list) {
            if (a.getAppointDate() == null || a.getStatus() == null) {
                continue;
            }
            // 0 待确认 / 1 已确认 才算「还没发生」；
            // 2 是「已到店」，把它算进来首页会一直挂着已经做完的单
            if (a.getStatus() != 0 && a.getStatus() != 1) {
                continue;
            }
            if (a.getAppointDate().isBefore(today)) {
                continue;
            }
            if (next == null || a.getAppointDate().isBefore(next.getAppointDate())) {
                next = a;
            }
        }
        return next;
    }
}
