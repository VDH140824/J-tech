package com.jtech.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jtech.dto.response.StudentConjugationResponse;
import com.jtech.repository.CoinTransactionRepository.CoinTransaction;
import com.jtech.entity.ConjugationForm;
import com.jtech.entity.Course;
import com.jtech.entity.Question;
import com.jtech.repository.CoinTransactionRepository;
import com.jtech.repository.ConjugationFormRepository;
import com.jtech.repository.LearningProgressRepository;
import com.jtech.repository.QuestionConjugationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import static com.jtech.entity.Question.Difficulty.EASY;
import static com.jtech.entity.Question.Difficulty.HARD;
import static com.jtech.entity.Question.Difficulty.MEDIUM;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * UC-21, UC-22, UC-23: học viên xem thể chia, xem cách chia và luyện tập chia thể.
 * Tên test SCxx_UTCIDnn khớp sheet trong Report5_Unit Test.xlsx.
 * Dữ liệu lấy theo seed doc/jtech.sql (đã chạy 20261130_conjugation_practice_n5.sql): 4 thể đã xuất bản (ます, ない, た, たい);
 * Thể ます 10 câu/lượt, 90 câu luyện tập (mỗi nhóm 30 câu).
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class StudentConjugationServiceTest {

    private static final long MASU = 1L;
    private static final long NAI = 2L;
    private static final long STUDENT = 2L;
    private static final String MATERIAL = "【Nhóm I】\nĐổi đuôi hàng う sang hàng い rồi thêm ます.\n書く → 書きます\n\n"
            + "【Nhóm II】\nBỏ る rồi thêm ます.\n食べる → 食べます\n\n【Nhóm III】\nする → します, 来る → 来ます";

    @Mock private ConjugationFormRepository forms;
    @Mock private QuestionConjugationRepository questions;
    @Mock private LearningProgressRepository progress;
    @Mock private LearningActivityService activities;
    @Mock private CoinRewardService coins;
    @Mock private CoinTransactionRepository coinTransactions;

    private StudentConjugationService service;
    private ConjugationForm masu;
    private List<Question> masuQuestions;

    private static Question q(long id, String content, String explanation, String answerData, Question.Difficulty difficulty) {
        Question q = new Question();
        q.setId(id);
        q.setConjugationFormId(MASU);
        q.setStatus(Question.QuestionStatus.ACTIVE);
        q.setIsExerciseQuestion(true);
        q.setDifficulty(difficulty);
        q.setContent(content);
        q.setExplanation(explanation);
        q.setAnswerData(answerData);
        return q;
    }

    @BeforeEach
    void setUp() {
        service = new StudentConjugationService(forms, questions, progress, activities, coins, coinTransactions,
                new ObjectMapper());
        masu = ConjugationForm.builder().id(MASU).code("MASU_FORM").nameVi("Thể ます").nameJp("ます形")
                .materialContent(MATERIAL).questionsPerPractice(10).displayOrder(1)
                .status(Course.Status.PUBLISHED).build();
        ConjugationForm nai = ConjugationForm.builder().id(NAI).code("NAI_FORM").nameVi("Thể ない").nameJp("ない形")
                .questionsPerPractice(10).displayOrder(4).status(Course.Status.PUBLISHED).build();
        ConjugationForm ta = ConjugationForm.builder().id(3L).code("TA_FORM").nameVi("Thể た").nameJp("た形")
                .questionsPerPractice(10).displayOrder(5).status(Course.Status.PUBLISHED).build();
        ConjugationForm tai = ConjugationForm.builder().id(4L).code("TAI_FORM").nameVi("Thể たい").nameJp("たい形")
                .questionsPerPractice(10).displayOrder(7).status(Course.Status.PUBLISHED).build();
        masuQuestions = List.of(
            q(1, "Chia động từ 勉強する (べんきょうする) sang thể ます.", "勉強する nhóm 3 (bất quy tắc): 勉強する → 勉強します.", "{\"verb\": \"勉強する\", \"reading\": \"べんきょうする\", \"verb_group\": 3, \"accepted_answers\": [\"勉強します\", \"べんきょうします\"]}", MEDIUM),
            q(2, "Chia động từ 座る (すわる) sang thể ます.", "座る nhóm 1: る → り + ます → 座ります.", "{\"verb\": \"座る\", \"reading\": \"すわる\", \"verb_group\": 1, \"accepted_answers\": [\"座ります\", \"すわります\"]}", MEDIUM),
            q(3, "Chia động từ 切る (きる) sang thể ます.", "切る nhóm 1: る → り + ます → 切ります.", "{\"verb\": \"切る\", \"reading\": \"きる\", \"verb_group\": 1, \"accepted_answers\": [\"切ります\", \"きります\"]}", HARD),
            q(4, "Chọn thể ます đúng của động từ 行く (いく).", "行く nhóm 1: く → き + ます → 行きます.", "{\"verb\": \"行く\", \"reading\": \"いく\", \"verb_group\": 1, \"options\": [\"行かます\", \"行きます\", \"行くます\", \"行けます\"], \"correct\": \"行きます\"}", HARD),
            q(5, "Chia động từ 寝る (ねる) sang thể ます.", "寝る nhóm 2: bỏ る thêm ます → 寝ます.", "{\"verb\": \"寝る\", \"reading\": \"ねる\", \"verb_group\": 2, \"accepted_answers\": [\"寝ます\", \"ねます\"]}", EASY),
            q(6, "Chia động từ 泳ぐ (およぐ) sang thể ます.", "泳ぐ nhóm 1: ぐ → ぎ + ます → 泳ぎます.", "{\"verb\": \"泳ぐ\", \"reading\": \"およぐ\", \"verb_group\": 1, \"accepted_answers\": [\"泳ぎます\", \"およぎます\"]}", MEDIUM),
            q(7, "Chia động từ する (する) sang thể ます.", "する nhóm 3 (bất quy tắc): する → します.", "{\"verb\": \"する\", \"reading\": \"する\", \"verb_group\": 3, \"accepted_answers\": [\"します\"]}", EASY),
            q(8, "Chọn thể ます đúng của động từ 歩く (あるく).", "歩く nhóm 1: く → き + ます → 歩きます.", "{\"verb\": \"歩く\", \"reading\": \"あるく\", \"verb_group\": 1, \"options\": [\"歩かます\", \"歩けます\", \"歩くます\", \"歩きます\"], \"correct\": \"歩きます\"}", EASY),
            q(9, "Chia động từ 来る (くる) sang thể ます.", "来る nhóm 3 (bất quy tắc): 来る（くる） → 来ます（きます）.", "{\"verb\": \"来る\", \"reading\": \"くる\", \"verb_group\": 3, \"accepted_answers\": [\"来ます\", \"きます\"]}", MEDIUM),
            q(10, "Chia động từ 使う (つかう) sang thể ます.", "使う nhóm 1: う → い + ます → 使います.", "{\"verb\": \"使う\", \"reading\": \"つかう\", \"verb_group\": 1, \"accepted_answers\": [\"使います\", \"つかいます\"]}", EASY),
            q(11, "Chia động từ 借りる (かりる) sang thể ます.", "借りる nhóm 2: bỏ る thêm ます → 借ります.", "{\"verb\": \"借りる\", \"reading\": \"かりる\", \"verb_group\": 2, \"accepted_answers\": [\"借ります\", \"かります\"]}", EASY),
            q(12, "Chọn thể ます đúng của động từ 疲れる (つかれる).", "疲れる nhóm 2: bỏ る thêm ます → 疲れます.", "{\"verb\": \"疲れる\", \"reading\": \"つかれる\", \"verb_group\": 2, \"options\": [\"疲れます\", \"疲れらます\", \"疲れります\", \"疲れるます\"], \"correct\": \"疲れます\"}", EASY),
            q(13, "Chia động từ 飲む (のむ) sang thể ます.", "飲む nhóm 1: む → み + ます → 飲みます.", "{\"verb\": \"飲む\", \"reading\": \"のむ\", \"verb_group\": 1, \"accepted_answers\": [\"飲みます\", \"のみます\"]}", EASY),
            q(14, "Chia động từ 止める (とめる) sang thể ます.", "止める nhóm 2: bỏ る thêm ます → 止めます.", "{\"verb\": \"止める\", \"reading\": \"とめる\", \"verb_group\": 2, \"accepted_answers\": [\"止めます\", \"とめます\"]}", EASY),
            q(15, "Chia động từ 休む (やすむ) sang thể ます.", "休む nhóm 1: む → み + ます → 休みます.", "{\"verb\": \"休む\", \"reading\": \"やすむ\", \"verb_group\": 1, \"accepted_answers\": [\"休みます\", \"やすみます\"]}", EASY),
            q(16, "Chọn thể ます đúng của động từ 調べる (しらべる).", "調べる nhóm 2: bỏ る thêm ます → 調べます.", "{\"verb\": \"調べる\", \"reading\": \"しらべる\", \"verb_group\": 2, \"options\": [\"調べります\", \"調べらます\", \"調べるます\", \"調べます\"], \"correct\": \"調べます\"}", EASY),
            q(17, "Chia động từ 言う (いう) sang thể ます.", "言う nhóm 1: う → い + ます → 言います.", "{\"verb\": \"言う\", \"reading\": \"いう\", \"verb_group\": 1, \"accepted_answers\": [\"言います\", \"いいます\"]}", EASY),
            q(18, "Chia động từ 買う (かう) sang thể ます.", "買う nhóm 1: う → い + ます → 買います.", "{\"verb\": \"買う\", \"reading\": \"かう\", \"verb_group\": 1, \"accepted_answers\": [\"買います\", \"かいます\"]}", EASY),
            q(19, "Chia động từ 読む (よむ) sang thể ます.", "読む nhóm 1: む → み + ます → 読みます.", "{\"verb\": \"読む\", \"reading\": \"よむ\", \"verb_group\": 1, \"accepted_answers\": [\"読みます\", \"よみます\"]}", EASY),
            q(20, "Chọn thể ます đúng của động từ 売る (うる).", "売る nhóm 1: る → り + ます → 売ります.", "{\"verb\": \"売る\", \"reading\": \"うる\", \"verb_group\": 1, \"options\": [\"売ります\", \"売るます\", \"売れます\", \"売らます\"], \"correct\": \"売ります\"}", MEDIUM),
            q(21, "Chia động từ 忘れる (わすれる) sang thể ます.", "忘れる nhóm 2: bỏ る thêm ます → 忘れます.", "{\"verb\": \"忘れる\", \"reading\": \"わすれる\", \"verb_group\": 2, \"accepted_answers\": [\"忘れます\", \"わすれます\"]}", EASY),
            q(22, "Chia động từ 吸う (すう) sang thể ます.", "吸う nhóm 1: う → い + ます → 吸います.", "{\"verb\": \"吸う\", \"reading\": \"すう\", \"verb_group\": 1, \"accepted_answers\": [\"吸います\", \"すいます\"]}", EASY),
            q(23, "Chia động từ 見る (みる) sang thể ます.", "見る nhóm 2: bỏ る thêm ます → 見ます.", "{\"verb\": \"見る\", \"reading\": \"みる\", \"verb_group\": 2, \"accepted_answers\": [\"見ます\", \"みます\"]}", EASY),
            q(24, "Chọn thể ます đúng của động từ 書く (かく).", "書く nhóm 1: く → き + ます → 書きます.", "{\"verb\": \"書く\", \"reading\": \"かく\", \"verb_group\": 1, \"options\": [\"書かます\", \"書けます\", \"書くます\", \"書きます\"], \"correct\": \"書きます\"}", EASY),
            q(25, "Chia động từ 食べる (たべる) sang thể ます.", "食べる nhóm 2: bỏ る thêm ます → 食べます.", "{\"verb\": \"食べる\", \"reading\": \"たべる\", \"verb_group\": 2, \"accepted_answers\": [\"食べます\", \"たべます\"]}", EASY),
            q(26, "Chia động từ 貸す (かす) sang thể ます.", "貸す nhóm 1: す → し + ます → 貸します.", "{\"verb\": \"貸す\", \"reading\": \"かす\", \"verb_group\": 1, \"accepted_answers\": [\"貸します\", \"かします\"]}", EASY),
            q(27, "Chia động từ 話す (はなす) sang thể ます.", "話す nhóm 1: す → し + ます → 話します.", "{\"verb\": \"話す\", \"reading\": \"はなす\", \"verb_group\": 1, \"accepted_answers\": [\"話します\", \"はなします\"]}", EASY),
            q(28, "Chọn thể ます đúng của động từ 住む (すむ).", "住む nhóm 1: む → み + ます → 住みます.", "{\"verb\": \"住む\", \"reading\": \"すむ\", \"verb_group\": 1, \"options\": [\"住めます\", \"住まます\", \"住みます\", \"住むます\"], \"correct\": \"住みます\"}", EASY),
            q(29, "Chia động từ 乗る (のる) sang thể ます.", "乗る nhóm 1: る → り + ます → 乗ります.", "{\"verb\": \"乗る\", \"reading\": \"のる\", \"verb_group\": 1, \"accepted_answers\": [\"乗ります\", \"のります\"]}", MEDIUM),
            q(30, "Chọn thể ます đúng của động từ 開ける (あける).", "開ける nhóm 2: bỏ る thêm ます → 開けます.", "{\"verb\": \"開ける\", \"reading\": \"あける\", \"verb_group\": 2, \"options\": [\"開けります\", \"開けます\", \"開けらます\", \"開けるます\"], \"correct\": \"開けます\"}", EASY),
            q(31, "Chia động từ 聞く (きく) sang thể ます.", "聞く nhóm 1: く → き + ます → 聞きます.", "{\"verb\": \"聞く\", \"reading\": \"きく\", \"meaning_vi\": \"nghe\", \"verb_group\": 1, \"accepted_answers\": [\"聞きます\", \"ききます\"]}", EASY),
            q(32, "Chia động từ 待つ (まつ) sang thể ます.", "待つ nhóm 1: つ → ち + ます → 待ちます.", "{\"verb\": \"待つ\", \"reading\": \"まつ\", \"meaning_vi\": \"đợi\", \"verb_group\": 1, \"accepted_answers\": [\"待ちます\", \"まちます\"]}", EASY),
            q(33, "Chia động từ 脱ぐ (ぬぐ) sang thể ます.", "脱ぐ nhóm 1: ぐ → ぎ + ます → 脱ぎます.", "{\"verb\": \"脱ぐ\", \"reading\": \"ぬぐ\", \"meaning_vi\": \"cởi\", \"verb_group\": 1, \"accepted_answers\": [\"脱ぎます\", \"ぬぎます\"]}", MEDIUM),
            q(34, "Chia động từ 急ぐ (いそぐ) sang thể ます.", "急ぐ nhóm 1: ぐ → ぎ + ます → 急ぎます.", "{\"verb\": \"急ぐ\", \"reading\": \"いそぐ\", \"meaning_vi\": \"vội\", \"verb_group\": 1, \"accepted_answers\": [\"急ぎます\", \"いそぎます\"]}", MEDIUM),
            q(35, "Chia động từ 遊ぶ (あそぶ) sang thể ます.", "遊ぶ nhóm 1: ぶ → び + ます → 遊びます.", "{\"verb\": \"遊ぶ\", \"reading\": \"あそぶ\", \"meaning_vi\": \"chơi\", \"verb_group\": 1, \"accepted_answers\": [\"遊びます\", \"あそびます\"]}", MEDIUM),
            q(36, "Chia động từ 呼ぶ (よぶ) sang thể ます.", "呼ぶ nhóm 1: ぶ → び + ます → 呼びます.", "{\"verb\": \"呼ぶ\", \"reading\": \"よぶ\", \"meaning_vi\": \"gọi\", \"verb_group\": 1, \"accepted_answers\": [\"呼びます\", \"よびます\"]}", MEDIUM),
            q(37, "Chia động từ 飛ぶ (とぶ) sang thể ます.", "飛ぶ nhóm 1: ぶ → び + ます → 飛びます.", "{\"verb\": \"飛ぶ\", \"reading\": \"とぶ\", \"meaning_vi\": \"bay\", \"verb_group\": 1, \"accepted_answers\": [\"飛びます\", \"とびます\"]}", MEDIUM),
            q(38, "Chia động từ 並ぶ (ならぶ) sang thể ます.", "並ぶ nhóm 1: ぶ → び + ます → 並びます.", "{\"verb\": \"並ぶ\", \"reading\": \"ならぶ\", \"meaning_vi\": \"xếp hàng\", \"verb_group\": 1, \"accepted_answers\": [\"並びます\", \"ならびます\"]}", MEDIUM),
            q(39, "Chia động từ 帰る (かえる) sang thể ます.", "帰る trông giống nhóm 2 nhưng là nhóm 1. 帰る nhóm 1: る → り + ます → 帰ります.", "{\"verb\": \"帰る\", \"reading\": \"かえる\", \"meaning_vi\": \"về\", \"verb_group\": 1, \"accepted_answers\": [\"帰ります\", \"かえります\"]}", HARD),
            q(40, "Chia động từ 入る (はいる) sang thể ます.", "入る trông giống nhóm 2 nhưng là nhóm 1. 入る nhóm 1: る → り + ます → 入ります.", "{\"verb\": \"入る\", \"reading\": \"はいる\", \"meaning_vi\": \"vào\", \"verb_group\": 1, \"accepted_answers\": [\"入ります\", \"はいります\"]}", HARD),
            q(41, "Chia động từ 走る (はしる) sang thể ます.", "走る trông giống nhóm 2 nhưng là nhóm 1. 走る nhóm 1: る → り + ます → 走ります.", "{\"verb\": \"走る\", \"reading\": \"はしる\", \"meaning_vi\": \"chạy\", \"verb_group\": 1, \"accepted_answers\": [\"走ります\", \"はしります\"]}", HARD),
            q(42, "Chia động từ 知る (しる) sang thể ます.", "知る trông giống nhóm 2 nhưng là nhóm 1. 知る nhóm 1: る → り + ます → 知ります.", "{\"verb\": \"知る\", \"reading\": \"しる\", \"meaning_vi\": \"biết\", \"verb_group\": 1, \"accepted_answers\": [\"知ります\", \"しります\"]}", HARD),
            q(43, "Chia động từ 起きる (おきる) sang thể ます.", "起きる nhóm 2: bỏ る thêm ます → 起きます.", "{\"verb\": \"起きる\", \"reading\": \"おきる\", \"meaning_vi\": \"thức dậy\", \"verb_group\": 2, \"accepted_answers\": [\"起きます\", \"おきます\"]}", EASY),
            q(44, "Chia động từ 閉める (しめる) sang thể ます.", "閉める nhóm 2: bỏ る thêm ます → 閉めます.", "{\"verb\": \"閉める\", \"reading\": \"しめる\", \"meaning_vi\": \"đóng\", \"verb_group\": 2, \"accepted_answers\": [\"閉めます\", \"しめます\"]}", EASY),
            q(45, "Chia động từ 出る (でる) sang thể ます.", "出る nhóm 2: bỏ る thêm ます → 出ます.", "{\"verb\": \"出る\", \"reading\": \"でる\", \"meaning_vi\": \"ra, rời\", \"verb_group\": 2, \"accepted_answers\": [\"出ます\", \"でます\"]}", EASY),
            q(46, "Chia động từ 入れる (いれる) sang thể ます.", "入れる nhóm 2: bỏ る thêm ます → 入れます.", "{\"verb\": \"入れる\", \"reading\": \"いれる\", \"meaning_vi\": \"cho vào\", \"verb_group\": 2, \"accepted_answers\": [\"入れます\", \"いれます\"]}", EASY),
            q(47, "Chia động từ 教える (おしえる) sang thể ます.", "教える nhóm 2: bỏ る thêm ます → 教えます.", "{\"verb\": \"教える\", \"reading\": \"おしえる\", \"meaning_vi\": \"dạy, chỉ\", \"verb_group\": 2, \"accepted_answers\": [\"教えます\", \"おしえます\"]}", EASY),
            q(48, "Chia động từ 覚える (おぼえる) sang thể ます.", "覚える nhóm 2: bỏ る thêm ます → 覚えます.", "{\"verb\": \"覚える\", \"reading\": \"おぼえる\", \"meaning_vi\": \"nhớ\", \"verb_group\": 2, \"accepted_answers\": [\"覚えます\", \"おぼえます\"]}", EASY),
            q(49, "Chia động từ 始める (はじめる) sang thể ます.", "始める nhóm 2: bỏ る thêm ます → 始めます.", "{\"verb\": \"始める\", \"reading\": \"はじめる\", \"meaning_vi\": \"bắt đầu\", \"verb_group\": 2, \"accepted_answers\": [\"始めます\", \"はじめます\"]}", EASY),
            q(50, "Chia động từ 見せる (みせる) sang thể ます.", "見せる nhóm 2: bỏ る thêm ます → 見せます.", "{\"verb\": \"見せる\", \"reading\": \"みせる\", \"meaning_vi\": \"cho xem\", \"verb_group\": 2, \"accepted_answers\": [\"見せます\", \"みせます\"]}", EASY),
            q(51, "Chia động từ 降りる (おりる) sang thể ます.", "降りる nhóm 2: bỏ る thêm ます → 降ります.", "{\"verb\": \"降りる\", \"reading\": \"おりる\", \"meaning_vi\": \"xuống (xe)\", \"verb_group\": 2, \"accepted_answers\": [\"降ります\", \"おります\"]}", EASY),
            q(52, "Chia động từ 生まれる (うまれる) sang thể ます.", "生まれる nhóm 2: bỏ る thêm ます → 生まれます.", "{\"verb\": \"生まれる\", \"reading\": \"うまれる\", \"meaning_vi\": \"được sinh ra\", \"verb_group\": 2, \"accepted_answers\": [\"生まれます\", \"うまれます\"]}", MEDIUM),
            q(53, "Chia động từ 着替える (きがえる) sang thể ます.", "着替える nhóm 2: bỏ る thêm ます → 着替えます.", "{\"verb\": \"着替える\", \"reading\": \"きがえる\", \"meaning_vi\": \"thay quần áo\", \"verb_group\": 2, \"accepted_answers\": [\"着替えます\", \"きがえます\"]}", MEDIUM),
            q(54, "Chia động từ 乗り換える (のりかえる) sang thể ます.", "乗り換える nhóm 2: bỏ る thêm ます → 乗り換えます.", "{\"verb\": \"乗り換える\", \"reading\": \"のりかえる\", \"meaning_vi\": \"đổi tàu xe\", \"verb_group\": 2, \"accepted_answers\": [\"乗り換えます\", \"のりかえます\"]}", MEDIUM),
            q(55, "Chia động từ 迎える (むかえる) sang thể ます.", "迎える nhóm 2: bỏ る thêm ます → 迎えます.", "{\"verb\": \"迎える\", \"reading\": \"むかえる\", \"meaning_vi\": \"đón\", \"verb_group\": 2, \"accepted_answers\": [\"迎えます\", \"むかえます\"]}", MEDIUM),
            q(56, "Chia động từ 考える (かんがえる) sang thể ます.", "考える nhóm 2: bỏ る thêm ます → 考えます.", "{\"verb\": \"考える\", \"reading\": \"かんがえる\", \"meaning_vi\": \"suy nghĩ\", \"verb_group\": 2, \"accepted_answers\": [\"考えます\", \"かんがえます\"]}", MEDIUM),
            q(57, "Chia động từ 片付ける (かたづける) sang thể ます.", "片付ける nhóm 2: bỏ る thêm ます → 片付けます.", "{\"verb\": \"片付ける\", \"reading\": \"かたづける\", \"meaning_vi\": \"dọn dẹp\", \"verb_group\": 2, \"accepted_answers\": [\"片付けます\", \"かたづけます\"]}", MEDIUM),
            q(58, "Chia động từ 集める (あつめる) sang thể ます.", "集める nhóm 2: bỏ る thêm ます → 集めます.", "{\"verb\": \"集める\", \"reading\": \"あつめる\", \"meaning_vi\": \"thu thập\", \"verb_group\": 2, \"accepted_answers\": [\"集めます\", \"あつめます\"]}", MEDIUM),
            q(59, "Chia động từ 捨てる (すてる) sang thể ます.", "捨てる nhóm 2: bỏ る thêm ます → 捨てます.", "{\"verb\": \"捨てる\", \"reading\": \"すてる\", \"meaning_vi\": \"vứt\", \"verb_group\": 2, \"accepted_answers\": [\"捨てます\", \"すてます\"]}", MEDIUM),
            q(60, "Chia động từ 着る (きる) sang thể ます.", "着る nhóm 2: bỏ る thêm ます → 着ます.", "{\"verb\": \"着る\", \"reading\": \"きる\", \"meaning_vi\": \"mặc (áo)\", \"verb_group\": 2, \"accepted_answers\": [\"着ます\", \"きます\"]}", HARD),
            q(61, "Chia động từ 変える (かえる) sang thể ます.", "変える nhóm 2: bỏ る thêm ます → 変えます.", "{\"verb\": \"変える\", \"reading\": \"かえる\", \"meaning_vi\": \"thay đổi\", \"verb_group\": 2, \"accepted_answers\": [\"変えます\", \"かえます\"]}", HARD),
            q(62, "Chia động từ 足りる (たりる) sang thể ます.", "足りる nhóm 2: bỏ る thêm ます → 足ります.", "{\"verb\": \"足りる\", \"reading\": \"たりる\", \"meaning_vi\": \"đủ\", \"verb_group\": 2, \"accepted_answers\": [\"足ります\", \"たります\"]}", HARD),
            q(63, "Chia động từ 落ちる (おちる) sang thể ます.", "落ちる nhóm 2: bỏ る thêm ます → 落ちます.", "{\"verb\": \"落ちる\", \"reading\": \"おちる\", \"meaning_vi\": \"rơi, rớt\", \"verb_group\": 2, \"accepted_answers\": [\"落ちます\", \"おちます\"]}", HARD),
            q(64, "Chia động từ 散歩する (さんぽする) sang thể ます.", "散歩する nhóm 3 (bất quy tắc): 散歩する → 散歩します.", "{\"verb\": \"散歩する\", \"reading\": \"さんぽする\", \"meaning_vi\": \"đi dạo\", \"verb_group\": 3, \"accepted_answers\": [\"散歩します\", \"さんぽします\"]}", EASY),
            q(65, "Chia động từ 洗濯する (せんたくする) sang thể ます.", "洗濯する nhóm 3 (bất quy tắc): 洗濯する → 洗濯します.", "{\"verb\": \"洗濯する\", \"reading\": \"せんたくする\", \"meaning_vi\": \"giặt\", \"verb_group\": 3, \"accepted_answers\": [\"洗濯します\", \"せんたくします\"]}", EASY),
            q(66, "Chia động từ 掃除する (そうじする) sang thể ます.", "掃除する nhóm 3 (bất quy tắc): 掃除する → 掃除します.", "{\"verb\": \"掃除する\", \"reading\": \"そうじする\", \"meaning_vi\": \"dọn dẹp\", \"verb_group\": 3, \"accepted_answers\": [\"掃除します\", \"そうじします\"]}", EASY),
            q(67, "Chia động từ 料理する (りょうりする) sang thể ます.", "料理する nhóm 3 (bất quy tắc): 料理する → 料理します.", "{\"verb\": \"料理する\", \"reading\": \"りょうりする\", \"meaning_vi\": \"nấu ăn\", \"verb_group\": 3, \"accepted_answers\": [\"料理します\", \"りょうりします\"]}", EASY),
            q(68, "Chia động từ 結婚する (けっこんする) sang thể ます.", "結婚する nhóm 3 (bất quy tắc): 結婚する → 結婚します.", "{\"verb\": \"結婚する\", \"reading\": \"けっこんする\", \"meaning_vi\": \"kết hôn\", \"verb_group\": 3, \"accepted_answers\": [\"結婚します\", \"けっこんします\"]}", EASY),
            q(69, "Chia động từ 質問する (しつもんする) sang thể ます.", "質問する nhóm 3 (bất quy tắc): 質問する → 質問します.", "{\"verb\": \"質問する\", \"reading\": \"しつもんする\", \"meaning_vi\": \"hỏi\", \"verb_group\": 3, \"accepted_answers\": [\"質問します\", \"しつもんします\"]}", EASY),
            q(70, "Chia động từ 練習する (れんしゅうする) sang thể ます.", "練習する nhóm 3 (bất quy tắc): 練習する → 練習します.", "{\"verb\": \"練習する\", \"reading\": \"れんしゅうする\", \"meaning_vi\": \"luyện tập\", \"verb_group\": 3, \"accepted_answers\": [\"練習します\", \"れんしゅうします\"]}", EASY),
            q(71, "Chia động từ 旅行する (りょこうする) sang thể ます.", "旅行する nhóm 3 (bất quy tắc): 旅行する → 旅行します.", "{\"verb\": \"旅行する\", \"reading\": \"りょこうする\", \"meaning_vi\": \"du lịch\", \"verb_group\": 3, \"accepted_answers\": [\"旅行します\", \"りょこうします\"]}", EASY),
            q(72, "Chia động từ 買い物する (かいものする) sang thể ます.", "買い物する nhóm 3 (bất quy tắc): 買い物する → 買い物します.", "{\"verb\": \"買い物する\", \"reading\": \"かいものする\", \"meaning_vi\": \"mua sắm\", \"verb_group\": 3, \"accepted_answers\": [\"買い物します\", \"かいものします\"]}", EASY),
            q(73, "Chia động từ 電話する (でんわする) sang thể ます.", "電話する nhóm 3 (bất quy tắc): 電話する → 電話します.", "{\"verb\": \"電話する\", \"reading\": \"でんわする\", \"meaning_vi\": \"gọi điện\", \"verb_group\": 3, \"accepted_answers\": [\"電話します\", \"でんわします\"]}", EASY),
            q(74, "Chia động từ 食事する (しょくじする) sang thể ます.", "食事する nhóm 3 (bất quy tắc): 食事する → 食事します.", "{\"verb\": \"食事する\", \"reading\": \"しょくじする\", \"meaning_vi\": \"dùng bữa\", \"verb_group\": 3, \"accepted_answers\": [\"食事します\", \"しょくじします\"]}", EASY),
            q(75, "Chia động từ 説明する (せつめいする) sang thể ます.", "説明する nhóm 3 (bất quy tắc): 説明する → 説明します.", "{\"verb\": \"説明する\", \"reading\": \"せつめいする\", \"meaning_vi\": \"giải thích\", \"verb_group\": 3, \"accepted_answers\": [\"説明します\", \"せつめいします\"]}", MEDIUM),
            q(76, "Chia động từ 紹介する (しょうかいする) sang thể ます.", "紹介する nhóm 3 (bất quy tắc): 紹介する → 紹介します.", "{\"verb\": \"紹介する\", \"reading\": \"しょうかいする\", \"meaning_vi\": \"giới thiệu\", \"verb_group\": 3, \"accepted_answers\": [\"紹介します\", \"しょうかいします\"]}", MEDIUM),
            q(77, "Chia động từ 準備する (じゅんびする) sang thể ます.", "準備する nhóm 3 (bất quy tắc): 準備する → 準備します.", "{\"verb\": \"準備する\", \"reading\": \"じゅんびする\", \"meaning_vi\": \"chuẩn bị\", \"verb_group\": 3, \"accepted_answers\": [\"準備します\", \"じゅんびします\"]}", MEDIUM),
            q(78, "Chia động từ 予約する (よやくする) sang thể ます.", "予約する nhóm 3 (bất quy tắc): 予約する → 予約します.", "{\"verb\": \"予約する\", \"reading\": \"よやくする\", \"meaning_vi\": \"đặt trước\", \"verb_group\": 3, \"accepted_answers\": [\"予約します\", \"よやくします\"]}", MEDIUM),
            q(79, "Chia động từ 案内する (あんないする) sang thể ます.", "案内する nhóm 3 (bất quy tắc): 案内する → 案内します.", "{\"verb\": \"案内する\", \"reading\": \"あんないする\", \"meaning_vi\": \"hướng dẫn\", \"verb_group\": 3, \"accepted_answers\": [\"案内します\", \"あんないします\"]}", MEDIUM),
            q(80, "Chia động từ 見学する (けんがくする) sang thể ます.", "見学する nhóm 3 (bất quy tắc): 見学する → 見学します.", "{\"verb\": \"見学する\", \"reading\": \"けんがくする\", \"meaning_vi\": \"tham quan học tập\", \"verb_group\": 3, \"accepted_answers\": [\"見学します\", \"けんがくします\"]}", MEDIUM),
            q(81, "Chia động từ 運転する (うんてんする) sang thể ます.", "運転する nhóm 3 (bất quy tắc): 運転する → 運転します.", "{\"verb\": \"運転する\", \"reading\": \"うんてんする\", \"meaning_vi\": \"lái xe\", \"verb_group\": 3, \"accepted_answers\": [\"運転します\", \"うんてんします\"]}", MEDIUM),
            q(82, "Chia động từ 修理する (しゅうりする) sang thể ます.", "修理する nhóm 3 (bất quy tắc): 修理する → 修理します.", "{\"verb\": \"修理する\", \"reading\": \"しゅうりする\", \"meaning_vi\": \"sửa chữa\", \"verb_group\": 3, \"accepted_answers\": [\"修理します\", \"しゅうりします\"]}", MEDIUM),
            q(83, "Chia động từ 留学する (りゅうがくする) sang thể ます.", "留学する nhóm 3 (bất quy tắc): 留学する → 留学します.", "{\"verb\": \"留学する\", \"reading\": \"りゅうがくする\", \"meaning_vi\": \"du học\", \"verb_group\": 3, \"accepted_answers\": [\"留学します\", \"りゅうがくします\"]}", MEDIUM),
            q(84, "Chia động từ 出張する (しゅっちょうする) sang thể ます.", "出張する nhóm 3 (bất quy tắc): 出張する → 出張します.", "{\"verb\": \"出張する\", \"reading\": \"しゅっちょうする\", \"meaning_vi\": \"đi công tác\", \"verb_group\": 3, \"accepted_answers\": [\"出張します\", \"しゅっちょうします\"]}", MEDIUM),
            q(85, "Chia động từ 持って来る (もってくる) sang thể ます.", "持って来る nhóm 3 (bất quy tắc): 持って来る（もってくる） → 持って来ます（もってきます）.", "{\"verb\": \"持って来る\", \"reading\": \"もってくる\", \"meaning_vi\": \"mang đến\", \"verb_group\": 3, \"accepted_answers\": [\"持って来ます\", \"もってきます\"]}", HARD),
            q(86, "Chia động từ 連れて来る (つれてくる) sang thể ます.", "連れて来る nhóm 3 (bất quy tắc): 連れて来る（つれてくる） → 連れて来ます（つれてきます）.", "{\"verb\": \"連れて来る\", \"reading\": \"つれてくる\", \"meaning_vi\": \"dẫn (ai) đến\", \"verb_group\": 3, \"accepted_answers\": [\"連れて来ます\", \"つれてきます\"]}", HARD),
            q(87, "Chia động từ 帰って来る (かえってくる) sang thể ます.", "帰って来る nhóm 3 (bất quy tắc): 帰って来る（かえってくる） → 帰って来ます（かえってきます）.", "{\"verb\": \"帰って来る\", \"reading\": \"かえってくる\", \"meaning_vi\": \"trở về\", \"verb_group\": 3, \"accepted_answers\": [\"帰って来ます\", \"かえってきます\"]}", HARD),
            q(88, "Chia động từ 行って来る (いってくる) sang thể ます.", "行って来る nhóm 3 (bất quy tắc): 行って来る（いってくる） → 行って来ます（いってきます）.", "{\"verb\": \"行って来る\", \"reading\": \"いってくる\", \"meaning_vi\": \"đi rồi về\", \"verb_group\": 3, \"accepted_answers\": [\"行って来ます\", \"いってきます\"]}", HARD),
            q(89, "Chia động từ 買って来る (かってくる) sang thể ます.", "買って来る nhóm 3 (bất quy tắc): 買って来る（かってくる） → 買って来ます（かってきます）.", "{\"verb\": \"買って来る\", \"reading\": \"かってくる\", \"meaning_vi\": \"mua về\", \"verb_group\": 3, \"accepted_answers\": [\"買って来ます\", \"かってきます\"]}", HARD),
            q(90, "Chia động từ 戻って来る (もどってくる) sang thể ます.", "戻って来る nhóm 3 (bất quy tắc): 戻って来る（もどってくる） → 戻って来ます（もどってきます）.", "{\"verb\": \"戻って来る\", \"reading\": \"もどってくる\", \"meaning_vi\": \"quay lại\", \"verb_group\": 3, \"accepted_answers\": [\"戻って来ます\", \"もどってきます\"]}", HARD));
        when(forms.findById(MASU)).thenReturn(Optional.of(masu));
        when(forms.findById(99L)).thenReturn(Optional.empty());
        when(forms.findByStatusOrderByDisplayOrderAscIdAsc(Course.Status.PUBLISHED)).thenReturn(List.of(masu, nai, ta, tai));
        when(questions.findStudentPracticeQuestions(MASU, Question.QuestionStatus.ACTIVE)).thenReturn(masuQuestions);
        // Thể ない / た / たい cũng có 90 câu như seed; nội dung câu không dùng trong test nên dùng lại danh sách Thể ます.
        for (long id = NAI; id <= 4L; id++) {
            when(questions.findStudentPracticeQuestions(id, Question.QuestionStatus.ACTIVE)).thenReturn(masuQuestions);
        }
        when(progress.findConjugationSummaries(STUDENT)).thenReturn(Map.of());
    }

    private static ResponseStatusException assertStatus(HttpStatus status, String message, Runnable call) {
        ResponseStatusException ex = assertThrows(ResponseStatusException.class, call::run);
        assertEquals(status, ex.getStatusCode());
        assertEquals(message, ex.getReason());
        return ex;
    }

    private static StudentConjugationResponse.CheckRequest answer(long questionId, String answer) {
        return new StudentConjugationResponse.CheckRequest(questionId, answer);
    }

    /** 10 đáp án cho các câu 1..10; wrong = số câu cố ý trả lời sai (gõ "abc"). */
    private Map<String, String> answers(int wrong) {
        Map<String, String> result = new LinkedHashMap<>();
        for (long id = 1; id <= 10; id++) {
            Question question = masuQuestions.get((int) id - 1);
            String correct = ConjugationAnswerData.read(question, new ObjectMapper()).correctAnswer();
            result.put(String.valueOf(id), id <= wrong ? "abc" : correct);
        }
        return result;
    }

    private StudentConjugationResponse.SubmitRequest submitRequest(Map<String, String> answers) {
        return new StudentConjugationResponse.SubmitRequest(0, "ALL", "typed", answers);
    }

    private void givenAttemptSaved() {
        when(activities.recordConjugationPracticeCompletion(anyLong(), anyLong(), anyInt(), anyString(), anyString(),
                anyInt(), anyInt(), any(BigDecimal.class), anyMap()))
                .thenReturn(new LearningActivityService.ExerciseRecord(501L,
                        new LearningActivityService.CompletionResult(true, 1, 1)));
        when(progress.findEnabledCoinReward("CONJUGATION")).thenReturn(Optional.of(10L));
    }

    // ===================== SC-01 listConjugationForms (StudentConjugationService.list)

    @Test
    void SC01_UTCID01_list_publishedForms_withQuestionCount() {
        List<StudentConjugationResponse.FormCard> cards = service.list("", 0, "ALL", STUDENT);

        assertEquals(List.of("Thể ます", "Thể ない", "Thể た", "Thể たい"),
                cards.stream().map(StudentConjugationResponse.FormCard::nameVi).toList());
        StudentConjugationResponse.FormCard card = cards.get(0);
        assertEquals("Thể ます", card.nameVi());
        assertEquals("ます形", card.nameJp());
        assertEquals(10, card.questionsPerPractice());
        assertEquals(90, card.questionCount());
        assertEquals(0, card.attemptCount());
        assertNull(card.bestScore());
        assertFalse(card.passed());
    }

    @Test
    void SC01_UTCID02_list_passedBefore_showsAttemptsAndBestScore() {
        when(progress.findConjugationSummaries(STUDENT)).thenReturn(Map.of(MASU,
                new LearningProgressRepository.ConjugationSummary(3, new BigDecimal("100.00"))));

        StudentConjugationResponse.FormCard card = service.list("", 0, "ALL", STUDENT).get(0);

        assertEquals(3, card.attemptCount());
        assertEquals(new BigDecimal("100.00"), card.bestScore());
        assertTrue(card.passed());
    }

    // ===================== SC-02 getConjugationForm (StudentConjugationService.detail)

    @Test
    void SC02_UTCID03_detail_showsMaterial() {
        StudentConjugationResponse.FormDetail detail = service.detail(MASU, 0, "ALL", STUDENT);

        assertEquals("Thể ます", detail.nameVi());
        assertEquals(MATERIAL, detail.materialContent());
    }

    @Test
    void SC02_UTCID04_detail_draftForm_notFound() {
        masu.setStatus(Course.Status.DRAFT);

        assertStatus(HttpStatus.NOT_FOUND, "Chưa có dữ liệu được tạo.", () -> service.detail(MASU, 0, "ALL", STUDENT));
    }

    // ===================== SC-03 startConjugationPractice (StudentConjugationService.start)

    @Test
    void SC03_UTCID05_start_allGroups_tenRandomQuestions() {
        StudentConjugationResponse.PracticeSession session = service.start(MASU, 0, "ALL", "typed");

        assertEquals("typed", session.mode());
        assertEquals(10, session.questions().size());
        assertEquals(10, session.questions().stream().map(StudentConjugationResponse.Question::id).distinct().count());
    }

    @Test
    void SC03_UTCID06_start_group2_tenGroup2Questions() {
        StudentConjugationResponse.PracticeSession session = service.start(MASU, 2, "ALL", "typed");

        assertEquals(10, session.questions().size());
        assertTrue(session.questions().stream().allMatch(q -> q.verbGroup() == 2));
    }

    @Test
    void SC03_UTCID07_start_group1Hard_sixQuestions() {
        StudentConjugationResponse.PracticeSession session = service.start(MASU, 1, "HARD", "typed");

        Set<String> verbs = session.questions().stream().map(StudentConjugationResponse.Question::verb)
                .collect(Collectors.toSet());
        assertEquals(Set.of("切る", "行く", "帰る", "入る", "走る", "知る"), verbs);
        assertEquals("HARD", session.difficulty());
    }

    @Test
    void SC03_UTCID08_start_noQuestionForSelection_notFound() {
        when(questions.findStudentPracticeQuestions(MASU, Question.QuestionStatus.ACTIVE)).thenReturn(masuQuestions.stream()
                .filter(q -> !(q.getDifficulty() == MEDIUM && q.getAnswerData().contains("\"verb_group\": 2")))
                .toList());

        assertStatus(HttpStatus.NOT_FOUND, "Chưa có dữ liệu được tạo.", () -> service.start(MASU, 2, "MEDIUM", "typed"));
    }

    @Test
    void SC03_UTCID09_start_choiceMode_fourOptionsWithCorrectAnswer() {
        StudentConjugationResponse.PracticeSession session = service.start(MASU, 0, "ALL", "choice");

        assertEquals("choice", session.mode());
        for (StudentConjugationResponse.Question question : session.questions()) {
            Question source = masuQuestions.get(question.id().intValue() - 1);
            String correct = ConjugationAnswerData.read(source, new ObjectMapper()).correctAnswer();
            assertEquals(4, question.options().size());
            assertTrue(question.options().contains(correct));
        }
    }

    // ===================== SC-04 checkConjugationAnswer (StudentConjugationService.check)

    @Test
    void SC04_UTCID10_check_kanjiAnswer_correct() {
        StudentConjugationResponse.CheckResult result = service.check(MASU, answer(25, "食べます"));

        assertTrue(result.correct());
        assertEquals("食べます", result.correctAnswer());
        assertEquals("食べる nhóm 2: bỏ る thêm ます → 食べます.", result.explanation());
    }

    @Test
    void SC04_UTCID11_check_katakanaWithSpaces_correct() {
        StudentConjugationResponse.CheckResult result = service.check(MASU, answer(13, " ノミ マス "));

        assertTrue(result.correct());
        assertEquals("飲みます", result.correctAnswer());
    }

    @Test
    void SC04_UTCID12_check_wrongAnswer_returnsCorrectAnswer() {
        StudentConjugationResponse.CheckResult result = service.check(MASU, answer(25, "abc"));

        assertFalse(result.correct());
        assertEquals("食べます", result.correctAnswer());
    }

    @Test
    void SC04_UTCID13_check_blankAnswer_badRequest() {
        assertStatus(HttpStatus.BAD_REQUEST, "Vui lòng nhập đáp án.", () -> service.check(MASU, answer(25, "   ")));
    }

    // ===================== SC-05 submitConjugationPractice (StudentConjugationService.submit)

    @Test
    void SC05_UTCID14_submit_sevenOfTen_notPassed_noCoins() {
        givenAttemptSaved();

        StudentConjugationResponse.Result result = service.submit(MASU, STUDENT, submitRequest(answers(3)));

        assertEquals(7, result.correctCount());
        assertEquals(new BigDecimal("70.00"), result.score());
        assertFalse(result.passed());
        assertEquals(0L, result.coinsAwarded());
        verify(activities).recordConjugationPracticeCompletion(eq(STUDENT), eq(MASU), eq(0), eq("ALL"), eq("typed"),
                eq(10), eq(7), eq(new BigDecimal("70.00")), anyMap());
        verify(coins, never()).awardCoins(anyLong(), any(), any(), anyString());
    }
}
