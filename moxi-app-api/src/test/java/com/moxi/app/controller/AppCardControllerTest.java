package com.moxi.app.controller;

import com.moxi.account.entity.AccTransaction;
import com.moxi.account.entity.MemberCard;
import com.moxi.account.mapper.AccTransactionMapper;
import com.moxi.account.service.MemberCardService;
import com.moxi.common.Result;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class AppCardControllerTest {

    /** LambdaQueryWrapper 生成 SQL 需要实体的 TableInfo，纯单测里要手动注册。 */
    @BeforeAll
    static void initTableInfo() {
        TableInfoHelper.initTableInfo(
                new MapperBuilderAssistant(new MybatisConfiguration(), ""), AccTransaction.class);
    }

    private MemberCard card(long id, long memberId) {
        MemberCard c = new MemberCard();
        c.setId(id);
        c.setMemberId(memberId);
        return c;
    }

    @Test
    void detailRejectsOtherMembersCard() {
        MemberCardService service = mock(MemberCardService.class);
        AccTransactionMapper txMapper = mock(AccTransactionMapper.class);
        when(service.findById(7L)).thenReturn(card(7L, 99L));
        AppCardController controller = new AppCardController(service, txMapper);

        Result<MemberCard> result = controller.cardDetail(1L, 7L);

        assertEquals(404, result.getCode());
        assertNull(result.getData());
    }

    @Test
    void detailReturnsOwnCard() {
        MemberCardService service = mock(MemberCardService.class);
        AccTransactionMapper txMapper = mock(AccTransactionMapper.class);
        when(service.findById(7L)).thenReturn(card(7L, 1L));
        AppCardController controller = new AppCardController(service, txMapper);

        Result<MemberCard> result = controller.cardDetail(1L, 7L);

        assertEquals(0, result.getCode());
        assertEquals(7L, result.getData().getId());
    }

    @Test
    void missingCardIsNotFound() {
        MemberCardService service = mock(MemberCardService.class);
        AccTransactionMapper txMapper = mock(AccTransactionMapper.class);
        when(service.findById(7L)).thenReturn(null);

        Result<MemberCard> result = new AppCardController(service, txMapper).cardDetail(1L, 7L);

        assertEquals(404, result.getCode());
    }

    @Test
    void transactionsClampLimitAndFilterByMember() {
        MemberCardService service = mock(MemberCardService.class);
        AccTransactionMapper txMapper = mock(AccTransactionMapper.class);
        when(txMapper.selectList(any())).thenReturn(List.<AccTransaction>of());

        Result<List<AccTransaction>> result =
                new AppCardController(service, txMapper).transactions(1L, null, 9999);

        assertEquals(0, result.getCode());
        // 上限被夹到 200，不能因为前端传大数就拉全表
        verify(txMapper).selectList(argThat(w ->
                w.getSqlSegment().contains("LIMIT 200")));
    }

    @Test
    void cardsAreScopedToTokenMember() {
        MemberCardService service = mock(MemberCardService.class);
        AccTransactionMapper txMapper = mock(AccTransactionMapper.class);
        when(service.listByMember(1L, 1)).thenReturn(List.of(card(7L, 1L)));

        Result<List<MemberCard>> result =
                new AppCardController(service, txMapper).cards(1L, 1);

        assertEquals(1, result.getData().size());
        verify(service).listByMember(1L, 1);
    }
}
