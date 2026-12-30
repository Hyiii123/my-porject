<template>
  <div class="bible-page">
    <!-- 顶部编辑感页头 -->
    <header class="bible-hero">
      <div class="bible-wrap">
        <div class="bible-hero-top">
          <div class="bible-hero-copy">
            <h1 class="bible-title">面试宝典</h1>
            <p class="bible-subtitle">
              沉淀每一场真实面试的题目、回答与原声录音，点击「AI 分析」按十分制给出整体总分与逐题点评。
            </p>
          </div>
          <div v-if="isLoggedIn" class="bible-hero-actions">
            <button type="button" class="btn-secondary" @click="openImportDialog">
              <el-icon><Upload /></el-icon>
              <span>上传录音导入</span>
            </button>
            <button type="button" class="btn-primary" @click="goMockInterview">
              <el-icon><Microphone /></el-icon>
              <span>去模拟面试</span>
            </button>
          </div>
        </div>

        <div v-if="isLoggedIn" class="bible-stats-strip">
          <div class="stat-item">
            <span class="stat-val">{{ totalAllCount }}</span>
            <span class="stat-lbl">全部场次</span>
          </div>
          <span class="stat-sep"></span>
          <div class="stat-item">
            <span class="stat-val">{{ stats.realCount || 0 }}</span>
            <span class="stat-lbl">真实面试</span>
          </div>
          <span class="stat-sep"></span>
          <div class="stat-item">
            <span class="stat-val">{{ totalMockCount }}</span>
            <span class="stat-lbl">模拟面试</span>
          </div>
          <span class="stat-sep"></span>
          <div class="stat-item">
            <span class="stat-val">{{ stats.totalQuestions || 0 }}</span>
            <span class="stat-lbl">沉淀题目</span>
          </div>
          <span class="stat-sep"></span>
          <div class="stat-item">
            <span class="stat-val mono" :class="scoreToneClass(stats.avgOverallScore)">
              {{ stats.avgOverallScore != null ? `${formatScore(stats.avgOverallScore)} / 10` : '—' }}
            </span>
            <span class="stat-lbl">宝典均分（十分制）</span>
          </div>
          <span class="stat-sep"></span>
          <div class="stat-item">
            <span class="stat-val">{{ totalAudioCount }}</span>
            <span class="stat-lbl">已绑录音</span>
          </div>
        </div>
      </div>
    </header>

    <!-- 未登录态：温和引导，零 401 噪音 -->
    <main v-if="!isLoggedIn" class="bible-wrap bible-guest">
      <section class="guest-panel">
        <div class="guest-copy">
          <h2>登录后开启你的私人面试复盘档案</h2>
          <p>
            每一场面试记录、绑定原声录音、逐题回答和十分制 AI 评分仅对你本人可见，严格隔离并持久化保存。
          </p>
          <ul class="guest-points">
            <li>支持上传录音（mp3 / m4a / wav / webm / ogg）永久绑定在旁，记录上传时间并支持进度跳转</li>
            <li>支持字幕/逐字稿一键 AI 拆题导入，也支持随时自定义新增与编辑每道问答</li>
            <li>点击「AI 分析」调用大模型，输出十分制整体总分、单题打分及答得好与否的详细解释</li>
          </ul>
          <button type="button" class="btn-primary guest-cta" @click="goLogin">
            登录并打开面试宝典
          </button>
        </div>
      </section>
    </main>

    <!-- 已登录：左侧场次台账 + 右侧音频与逐题评阅工作台 -->
    <main v-else class="bible-wrap bible-workspace">
      <!-- 左侧场次列表 -->
      <aside class="ledger-col">
        <div class="ledger-search-box">
          <div class="category-tabs">
            <button
              type="button"
              class="cat-tab"
              :class="{ active: categoryFilter === 'all' }"
              @click="switchCategory('all')"
            >
              全部 <span>{{ totalAllCount }}</span>
            </button>
            <button
              type="button"
              class="cat-tab"
              :class="{ active: categoryFilter === 'real' }"
              @click="switchCategory('real')"
            >
              真实面试 <span>{{ stats.realCount || 0 }}</span>
            </button>
            <button
              type="button"
              class="cat-tab"
              :class="{ active: categoryFilter === 'mock' }"
              @click="switchCategory('mock')"
            >
              模拟面试 <span>{{ totalMockCount }}</span>
            </button>
          </div>
          <el-input
            v-model="keyword"
            placeholder="搜索公司、岗位、题目或回答"
            clearable
            size="default"
            @keyup.enter="loadRecords(true)"
            @clear="loadRecords(true)"
          >
            <template #prefix>
              <el-icon><Search /></el-icon>
            </template>
          </el-input>
          <div class="ledger-filters">
            <button
              type="button"
              class="filter-pill"
              :class="{ active: filterMode === 'all' }"
              @click="switchFilter('all')"
            >
              全部
            </button>
            <button
              type="button"
              class="filter-pill"
              :class="{ active: filterMode === 'analyzed' }"
              @click="switchFilter('analyzed')"
            >
              已评分
            </button>
            <button
              type="button"
              class="filter-pill"
              :class="{ active: filterMode === 'audio' }"
              @click="switchFilter('audio')"
            >
              有录音
            </button>
          </div>
        </div>

        <div v-loading="listLoading" class="ledger-list">
          <div v-if="!listLoading && combinedEntries.length === 0" class="ledger-empty">
            <p>还没有匹配的面试记录</p>
            <button type="button" class="text-link" @click="goMockInterview">去模拟面试</button>
          </div>

          <button
            v-for="entry in combinedEntries"
            :key="entry.key"
            type="button"
            class="ledger-row"
            :class="{ active: isEntryActive(entry) }"
            @click="selectEntry(entry)"
          >
            <div class="row-head">
              <span class="row-title">{{ entry.title }}</span>
              <span
                v-if="entry.source === 'bible'"
                class="row-score mono"
                :class="entry.raw.overallScore != null ? scoreToneClass(entry.raw.overallScore) : 'is-pending'"
              >
                {{ entry.raw.overallScore != null ? formatScore(entry.raw.overallScore) : '待评' }}
              </span>
              <span
                v-else
                class="row-score mono"
                :class="entry.raw.status === 2 && entry.raw.score != null ? 'tone-mid' : 'is-pending'"
              >
                {{ entry.raw.status === 2 && entry.raw.score != null ? `${entry.raw.score}分` : sessionStatusLabel(entry.raw.status) }}
              </span>
            </div>
            <div v-if="entry.metaLine" class="row-meta">{{ entry.metaLine }}</div>
            <div class="row-foot">
              <span class="row-time mono">{{ formatDateTimeShort(entry.sortTime) }}</span>
              <span class="row-tags">
                <span class="cat-badge" :class="entry.category === 'mock' ? 'is-mock' : 'is-real'">
                  {{ entry.source === 'session' ? '模拟 · 考场' : (entry.category === 'mock' ? '模拟' : '真实') }}
                </span>
                <span>{{ entry.countLabel }}</span>
                <span v-if="entry.hasAudio" class="audio-dot" title="已绑定录音">录音</span>
              </span>
            </div>
          </button>
        </div>
      </aside>

      <!-- 右侧评阅工作台 -->
      <section v-loading="detailLoading" class="desk-col">
        <div v-if="!activeRecord && !activeSession && !detailLoading" class="desk-empty">
          <h2>从左侧选择一场面试，或去模拟面试</h2>
          <p>你可以在全真考场完成 AI 模拟面试，或者上传面试录音配合逐字稿一键导入，再用 AI 按十分制复盘打分。</p>
          <div class="desk-empty-actions">
            <button type="button" class="btn-secondary" @click="openImportDialog">上传录音导入</button>
            <button type="button" class="btn-primary" @click="goMockInterview">去模拟面试</button>
          </div>
        </div>

        <!-- 模拟面试永久评测档案详情（从全真考场迁移至此，永不自动删除） -->
        <template v-else-if="activeSession">
          <div class="desk-header">
            <div class="desk-title-block">
              <div class="desk-title-row">
                <h2 class="desk-title">{{ activeSession.targetJob }}</h2>
                <span class="cat-badge is-mock">模拟面试 · 考场</span>
                <span class="perm-tag">永久记录 · 不自动删除</span>
              </div>
              <div class="desk-meta-row">
                <span>{{ activeSession.companyTarget }}</span>
                <span class="mono">轮次 {{ activeSession.currentTurn }}/{{ activeSession.totalTurns }}</span>
                <span class="mono">{{ formatDateTime(activeSession.createTime) }}</span>
                <span>{{ sessionStatusLabel(activeSession.status) }}</span>
              </div>
            </div>

            <div class="desk-score-actions">
              <div class="overall-score-box tone-mid">
                <span class="score-num mono">
                  {{ activeSession.status === 2 && activeSession.score != null ? activeSession.score : '—' }}
                </span>
                <span class="score-denom">/ 100</span>
                <span class="score-cap">综合分</span>
              </div>
              <button type="button" class="btn-analyze" @click="openSessionRoomOrReport(activeSession)">
                <span>{{ activeSession.status === 2 ? '查看完整报告' : (activeSession.status === 3 ? '回顾实录' : '回到考场') }}</span>
              </button>
            </div>
          </div>

          <div class="desk-subbar">
            <div class="subbar-left">
              <button
                type="button"
                class="sub-btn"
                :disabled="convertingSession"
                @click="convertSessionToBible(activeSession)"
              >
                <el-icon><MagicStick /></el-icon>
                {{ convertingSession ? '导入并评分中…' : '导入宝典并用十分制 AI 分析' }}
              </button>
              <span v-if="activeSession.report" class="stage-tag">
                {{ activeSession.report.offerDecision }} · {{ activeSession.report.levelMatch }}
              </span>
            </div>
            <button type="button" class="sub-btn danger" @click="handleDeleteMockSession(activeSession)">
              <el-icon><Delete /></el-icon> 删除记录
            </button>
          </div>

          <!-- 考场绑定永久录音 -->
          <section v-if="sessionRecordings.length > 0" class="audio-bar">
            <div class="audio-bar-top">
              <div class="audio-info">
                <span class="audio-badge">考场永久录音（{{ sessionRecordings.length }} 段）</span>
              </div>
            </div>
            <div v-for="rec in sessionRecordings" :key="rec.id" class="session-rec-item">
              <div class="audio-bar-top">
                <span class="audio-name">{{ rec.title || rec.originalName }}</span>
                <div class="audio-actions">
                  <span class="audio-specs mono">{{ formatDuration(rec.durationSeconds) }} · {{ formatBytes(rec.fileSize) }}</span>
                  <span class="audio-time mono">{{ formatDateTime(rec.createTime) }}</span>
                  <button type="button" class="sub-btn" @click="playSessionRecording(rec)">
                    {{ playingRecId === rec.id ? '加载中…' : '播放' }}
                  </button>
                  <button type="button" class="sub-btn" @click="downloadSessionRecording(rec)">下载</button>
                </div>
              </div>
              <audio
                v-if="playingRecBlobUrl && playingRecActiveId === rec.id"
                :src="playingRecBlobUrl"
                controls
                autoplay
                class="audio-player"
              ></audio>
            </div>
          </section>

          <!-- 问答实录 -->
          <section class="items-section">
            <div class="items-head">
              <h3>模拟面试问答实录（{{ (activeSession.turns || []).length }} 轮）</h3>
            </div>
            <div v-if="!activeSession.turns || activeSession.turns.length === 0" class="items-empty">
              <p>该场次暂未产生问答记录。</p>
            </div>
            <ol v-else class="qa-list">
              <li v-for="turn in activeSession.turns" :key="turn.id" class="qa-row">
                <div class="qa-row-top">
                  <div class="qa-index mono">{{ String(turn.turnNum || 1).padStart(2, '0') }}</div>
                  <div class="qa-main-head">
                    <h4 class="qa-question">{{ turn.question }}</h4>
                    <div class="qa-meta-line">
                      <span v-if="turn.dimension" class="stage-tag">{{ turn.dimension }}</span>
                      <span v-if="turn.answerTime || turn.createTime" class="qa-time mono">
                        {{ formatDateTimeShort(turn.answerTime || turn.createTime) }}
                      </span>
                    </div>
                  </div>
                  <div class="qa-score-col">
                    <span class="qa-score mono" :class="turn.turnScore != null ? 'tone-mid' : 'is-pending'">
                      {{ turn.turnScore != null ? turn.turnScore : '—' }}
                    </span>
                    <span class="qa-score-sub">/ 100</span>
                  </div>
                </div>
                <div class="qa-answer-block">
                  <span class="block-label">我的回答</span>
                  <p v-if="turn.userAnswer" class="qa-answer-text">{{ turn.userAnswer }}</p>
                  <p v-else class="qa-answer-empty">本轮未作答。</p>
                </div>
                <div v-if="turn.aiFeedback" class="qa-eval-block">
                  <div class="eval-line is-exp">
                    <span class="eval-tag">点评</span>
                    <p>{{ turn.aiFeedback }}</p>
                  </div>
                </div>
              </li>
            </ol>
          </section>
        </template>

        <template v-else-if="activeRecord">
          <!-- 场次标题与「AI 分析」核心操作条 -->
          <div class="desk-header">
            <div class="desk-title-block">
              <div class="desk-title-row">
                <h2 class="desk-title">{{ activeRecord.title }}</h2>
                <span class="cat-badge" :class="activeRecord.category === 'mock' ? 'is-mock' : 'is-real'">
                  {{ activeRecord.category === 'mock' ? '模拟面试' : '真实面试' }}
                </span>
                <span v-if="activeRecord.roundStage" class="stage-tag">{{ activeRecord.roundStage }}</span>
              </div>
              <div class="desk-meta-row">
                <span v-if="activeRecord.company">{{ activeRecord.company }}</span>
                <span v-if="activeRecord.position">{{ activeRecord.position }}</span>
                <span class="mono">{{ formatDateTime(activeRecord.interviewDate || activeRecord.createTime) }}</span>
                <span v-if="activeRecord.tags" class="tags-inline">{{ activeRecord.tags }}</span>
              </div>
            </div>

            <!-- 总分与旁边醒目的「AI 分析」按钮 -->
            <div class="desk-score-actions">
              <div class="overall-score-box" :class="scoreToneClass(activeRecord.overallScore)">
                <span class="score-num mono">
                  {{ activeRecord.overallScore != null ? formatScore(activeRecord.overallScore) : '—' }}
                </span>
                <span class="score-denom">/ 10</span>
                <span class="score-cap">总分</span>
              </div>
              <button
                type="button"
                class="btn-analyze"
                :disabled="analyzing"
                @click="handleAnalyzeRecord"
              >
                <el-icon v-if="analyzing" class="is-loading"><Loading /></el-icon>
                <el-icon v-else><MagicStick /></el-icon>
                <span>{{ analyzing ? 'AI 分析中…' : (activeRecord.overallScore != null ? '重新 AI 分析' : 'AI 分析') }}</span>
              </button>
            </div>
          </div>

          <!-- 辅助操作工具行 -->
          <div class="desk-subbar">
            <div class="subbar-left">
              <button type="button" class="sub-btn" @click="openEditRecordDialog">
                <el-icon><Edit /></el-icon> 编辑记录
              </button>
              <button type="button" class="sub-btn" @click="openParseDialog">
                <el-icon><Document /></el-icon> 逐字稿拆题
              </button>
              <button type="button" class="sub-btn" @click="triggerAttachAudio">
                <el-icon><Microphone /></el-icon> {{ activeRecord.hasAudio ? '更换录音' : '绑定录音' }}
              </button>
              <input
                ref="attachAudioInput"
                type="file"
                accept="audio/*,.mp3,.m4a,.wav,.webm,.ogg,.aac,.mp4"
                class="hidden-input"
                @change="handleAttachAudioChange"
              />
            </div>
            <button type="button" class="sub-btn danger" @click="handleDeleteRecord">
              <el-icon><Delete /></el-icon> 删除本场
            </button>
          </div>

          <!-- 录音绑定区（常驻在题目上方/身旁，显示时间与进度控制） -->
          <section class="audio-bar">
            <template v-if="activeRecord.hasAudio">
              <div class="audio-bar-top">
                <div class="audio-info">
                  <span class="audio-badge">原声录音</span>
                  <span class="audio-name">{{ activeRecord.audioOriginalName || '已绑定面试录音' }}</span>
                  <span class="audio-specs mono">
                    {{ formatDuration(activeRecord.audioDurationSeconds || audioDuration) }} · {{ formatBytes(activeRecord.audioFileSize) }}
                  </span>
                </div>
                <div class="audio-actions">
                  <span class="audio-time mono">绑定于 {{ formatDateTime(activeRecord.audioUploadedAt || activeRecord.createTime) }}</span>
                  <select v-model.number="playbackRate" class="rate-select" @change="applyPlaybackRate" title="播放倍速">
                    <option :value="0.8">0.8x</option>
                    <option :value="1">1.0x</option>
                    <option :value="1.25">1.25x</option>
                    <option :value="1.5">1.5x</option>
                    <option :value="2">2.0x</option>
                  </select>
                  <button type="button" class="sub-btn" @click="handleDownloadAudio">下载</button>
                  <button type="button" class="sub-btn danger" @click="handleDeleteAudio">移除</button>
                </div>
              </div>
              <div v-if="audioLoading" class="audio-hint">正在加载鉴权音频流…</div>
              <div v-else-if="audioError" class="audio-hint is-err">{{ audioError }}</div>
              <audio
                v-show="audioBlobUrl"
                ref="audioEl"
                :src="audioBlobUrl"
                controls
                preload="metadata"
                class="audio-player"
                @loadedmetadata="onAudioMetadata"
                @timeupdate="onAudioTimeUpdate"
              ></audio>
              <p v-if="!hasAnyItems && activeRecord.transcriptSource === 'none'" class="audio-note">
                录音已永久绑定。当前服务端未开通 Whisper 自动转写，可点击上方「逐字稿拆题」粘贴或上传 .txt/.srt/.vtt 字幕一键拆题，或直接手动添加题目。
              </p>
            </template>
            <template v-else>
              <div class="audio-empty-row">
                <div>
                  <span class="audio-empty-title">本场暂未绑定录音</span>
                  <span class="audio-empty-sub">上传 mp3 / m4a / wav / webm / ogg 原声（≤80MB），支持按题目时间点一键跳转回放。</span>
                </div>
                <button type="button" class="btn-secondary compact" @click="triggerAttachAudio">
                  上传并绑定录音
                </button>
              </div>
            </template>
          </section>

          <!-- AI 整体评价（总分摘要） -->
          <section v-if="activeRecord.overallSummary" class="overall-summary-box">
            <div class="summary-head">
              <span class="summary-title">AI 整体评价</span>
              <span class="summary-meta mono">
                {{ formatModelLabel(activeRecord.aiModel) }} · {{ formatDateTime(activeRecord.aiAnalyzedAt) }}
              </span>
            </div>
            <p class="summary-text">{{ activeRecord.overallSummary }}</p>
          </section>

          <!-- 备注（若填写） -->
          <section v-if="activeRecord.notes" class="record-notes-box">
            <span class="notes-label">个人复盘备注：</span>{{ activeRecord.notes }}
          </section>

          <!-- 题目与回答 + 十分制逐题分析列表 -->
          <section class="items-section">
            <div class="items-head">
              <div class="items-head-left">
                <h3>面试题目与作答（{{ items.length }} 题）</h3>
                <span v-if="analyzedItemCount > 0" class="analyzed-hint">已评分 {{ analyzedItemCount }} / {{ items.length }}</span>
              </div>
              <button type="button" class="btn-secondary compact" @click="openAddItemDialog">
                <el-icon><Plus /></el-icon> 添加题目
              </button>
            </div>

            <div v-if="items.length === 0" class="items-empty">
              <p>本场还没有录入具体题目。</p>
              <div class="items-empty-btns">
                <button type="button" class="btn-secondary compact" @click="openParseDialog">从逐字稿一键拆题</button>
                <button type="button" class="btn-primary compact" @click="openAddItemDialog">手动添加第一题</button>
              </div>
            </div>

            <ol v-else class="qa-list">
              <li v-for="(item, idx) in items" :key="item.id" class="qa-row">
                <div class="qa-row-top">
                  <div class="qa-index mono">{{ String(idx + 1).padStart(2, '0') }}</div>
                  <div class="qa-main-head">
                    <h4 class="qa-question">{{ item.questionText }}</h4>
                    <div class="qa-meta-line">
                      <button
                        v-if="item.timestampSec != null && activeRecord.hasAudio"
                        type="button"
                        class="ts-chip mono"
                        title="点击跳转录音至此时间点"
                        @click="seekAudio(item.timestampSec)"
                      >
                        跳转 {{ formatDuration(item.timestampSec) }}
                      </button>
                      <span v-else-if="item.timestampSec != null" class="ts-plain mono">
                        {{ formatDuration(item.timestampSec) }}
                      </span>
                      <span class="qa-time mono">{{ formatDateTimeShort(item.questionTime || item.createTime) }}</span>
                      <span v-if="item.verdict" class="verdict-pill" :class="verdictToneClass(item.verdict)">
                        {{ item.verdict }}
                      </span>
                    </div>
                  </div>
                  <div class="qa-score-col">
                    <span
                      class="qa-score mono"
                      :class="item.score != null ? scoreToneClass(item.score) : 'is-pending'"
                    >
                      {{ item.score != null ? formatScore(item.score) : '—' }}
                    </span>
                    <span class="qa-score-sub">/ 10</span>
                  </div>
                </div>

                <!-- 我的回答 -->
                <div class="qa-answer-block">
                  <span class="block-label">我的回答</span>
                  <p v-if="item.userAnswer" class="qa-answer-text">{{ item.userAnswer }}</p>
                  <p v-else class="qa-answer-empty">暂未填写回答，点击「编辑」补充后再点 AI 评分。</p>
                </div>

                <!-- AI 单题分析解释（答得好 / 不足 / 综合解释） -->
                <div v-if="item.score != null || item.aiExplanation || item.aiGoodPoints || item.aiIssues" class="qa-eval-block">
                  <div v-if="item.aiGoodPoints" class="eval-line is-good">
                    <span class="eval-tag">亮点</span>
                    <p>{{ item.aiGoodPoints }}</p>
                  </div>
                  <div v-if="item.aiIssues" class="eval-line is-issue">
                    <span class="eval-tag">不足</span>
                    <p>{{ item.aiIssues }}</p>
                  </div>
                  <div v-if="item.aiExplanation" class="eval-line is-exp">
                    <span class="eval-tag">解析</span>
                    <p>{{ item.aiExplanation }}</p>
                  </div>
                </div>

                <!-- 单题操作 -->
                <div class="qa-actions">
                  <button
                    type="button"
                    class="row-action"
                    :disabled="itemAnalyzingId === item.id"
                    @click="handleAnalyzeSingleItem(item)"
                  >
                    {{ itemAnalyzingId === item.id ? '评阅中…' : (item.score != null ? 'AI 重评' : 'AI 评分') }}
                  </button>
                  <button type="button" class="row-action" @click="openEditItemDialog(item)">编辑</button>
                  <button type="button" class="row-action danger" @click="handleDeleteItem(item)">删除</button>
                </div>
              </li>
            </ol>
          </section>
        </template>
      </section>
    </main>

    <!-- 弹窗 1：上传录音一键导入 -->
    <el-dialog
      v-model="importVisible"
      title="上传录音一键导入"
      width="640px"
      destroy-on-close
      :close-on-click-modal="false"
    >
      <div class="dlg-form">
        <div class="form-row">
          <label class="form-label">面试录音文件（mp3 / m4a / wav / webm / ogg / aac，≤80MB）</label>
          <div class="file-picker">
            <input
              ref="importAudioInput"
              type="file"
              accept="audio/*,.mp3,.m4a,.wav,.webm,.ogg,.aac,.mp4"
              @change="onImportAudioPicked"
            />
            <span v-if="importForm.audioFile" class="picked-meta mono">
              已选：{{ importForm.audioFile.name }}（{{ formatBytes(importForm.audioFile.size) }}<template v-if="importForm.durationSeconds > 0"> · {{ formatDuration(importForm.durationSeconds) }}</template>）
            </span>
          </div>
        </div>

        <div class="form-grid-2">
          <div class="form-row">
            <label class="form-label">场次标题（留空可自动命名）</label>
            <el-input v-model="importForm.title" placeholder="例如：美团 后端一面" />
          </div>
          <div class="form-row">
            <label class="form-label">公司</label>
            <el-input v-model="importForm.company" placeholder="例如：美团" />
          </div>
          <div class="form-row">
            <label class="form-label">岗位</label>
            <el-input v-model="importForm.position" placeholder="例如：后端开发工程师" />
          </div>
          <div class="form-row">
            <label class="form-label">轮次</label>
            <el-select v-model="importForm.roundStage" placeholder="选择轮次" clearable style="width: 100%">
              <el-option v-for="r in roundOptions" :key="r" :label="r" :value="r" />
            </el-select>
          </div>
        </div>

        <div class="form-row">
          <label class="form-label">面试分类 *</label>
          <el-radio-group v-model="importForm.category">
            <el-radio-button label="real">真实面试</el-radio-button>
            <el-radio-button label="mock">模拟面试</el-radio-button>
          </el-radio-group>
        </div>

        <div class="form-row">
          <label class="form-label">面试时间</label>
          <el-date-picker
            v-model="importForm.interviewDate"
            type="datetime"
            format="YYYY-MM-DD HH:mm"
            value-format="YYYY-MM-DD HH:mm:ss"
            placeholder="选择面试发生时间"
            style="width: 100%"
          />
        </div>

        <div class="form-row">
          <div class="label-with-tools">
            <label class="form-label">字幕/逐字稿（可选：支持飞书妙记 / 腾讯会议 / 通义听悟导出）</label>
            <div class="tool-chip-group">
              <button type="button" class="tool-chip" :disabled="ocrLoading" @click="triggerOcrPick('import')">
                {{ ocrLoading ? 'OCR 识别中…' : '图片/PDF OCR' }}
              </button>
              <button type="button" class="tool-chip" :class="{ active: isDictating }" @click="toggleDictation('import')">
                {{ isDictating ? '停止语音听写' : '实时语音听写' }}
              </button>
            </div>
          </div>
          <input
            ref="ocrFileInputRef"
            type="file"
            accept=".png,.jpg,.jpeg,.webp,.bmp,.pdf,image/*,application/pdf"
            class="hidden-input"
            @change="handleOcrFilePicked"
          />
          <div class="file-picker compact">
            <input
              ref="importTranscriptInput"
              type="file"
              accept=".txt,.srt,.vtt,.lrc,.md"
              @change="onImportTranscriptPicked"
            />
            <span v-if="importForm.transcriptFile" class="picked-meta">{{ importForm.transcriptFile.name }}</span>
          </div>
          <el-input
            v-model="importForm.transcriptText"
            type="textarea"
            :rows="5"
            placeholder="可粘贴完整面试对话逐字稿，或使用「问：.../答：...」格式，AI 将自动拆出每道题目与回答；也可仅上传录音，稍后再补录文本。"
          />
          <p class="form-tip">
            说明：若仅上传录音且服务端已开通 Whisper 转写接口，将自动转文字并拆题；否则会先永久绑定录音并记录时间，方便你后续补传字幕或手动录入。
          </p>
        </div>

        <el-checkbox v-model="importForm.autoAnalyze">导入题目后立即调用 AI 分析（十分制总分 + 逐题打分）</el-checkbox>
      </div>
      <template #footer>
        <el-button @click="importVisible = false">取消</el-button>
        <el-button type="primary" :loading="importing" @click="submitImport">
          {{ importing ? '导入中…' : '一键导入' }}
        </el-button>
      </template>
    </el-dialog>

    <!-- 弹窗 2：新增 / 编辑整场面试记录 -->
    <el-dialog
      v-model="recordDialogVisible"
      :title="recordDialogMode === 'create' ? '新增面试记录' : '编辑面试记录'"
      width="740px"
      destroy-on-close
      :close-on-click-modal="false"
    >
      <div class="dlg-form">
        <div class="form-row">
          <label class="form-label">场次标题 *</label>
          <el-input v-model="recordForm.title" placeholder="例如：阿里淘天 Java 暑期一面复盘" />
        </div>
        <div class="form-row">
          <label class="form-label">面试分类 *</label>
          <el-radio-group v-model="recordForm.category">
            <el-radio-button label="real">真实面试</el-radio-button>
            <el-radio-button label="mock">模拟面试</el-radio-button>
          </el-radio-group>
        </div>
        <div class="form-grid-3">
          <div class="form-row">
            <label class="form-label">公司</label>
            <el-input v-model="recordForm.company" placeholder="字节跳动" />
          </div>
          <div class="form-row">
            <label class="form-label">岗位</label>
            <el-input v-model="recordForm.position" placeholder="后端研发" />
          </div>
          <div class="form-row">
            <label class="form-label">轮次</label>
            <el-select v-model="recordForm.roundStage" placeholder="选择轮次" clearable style="width: 100%">
              <el-option v-for="r in roundOptions" :key="r" :label="r" :value="r" />
            </el-select>
          </div>
        </div>
        <div class="form-grid-2">
          <div class="form-row">
            <label class="form-label">面试时间</label>
            <el-date-picker
              v-model="recordForm.interviewDate"
              type="datetime"
              format="YYYY-MM-DD HH:mm"
              value-format="YYYY-MM-DDTHH:mm:ss"
              placeholder="选择面试时间"
              style="width: 100%"
            />
          </div>
          <div class="form-row">
            <label class="form-label">标签（逗号分隔）</label>
            <el-input v-model="recordForm.tags" placeholder="高并发, Redis, 分布式" />
          </div>
        </div>
        <div class="form-row">
          <label class="form-label">个人复盘备注</label>
          <el-input v-model="recordForm.notes" type="textarea" :rows="2" placeholder="记录面试官反馈、整体节奏或待查漏点" />
        </div>

        <div class="dlg-qa-header">
          <label class="form-label">题目与回答（{{ recordForm.items.length }} 题）</label>
          <button type="button" class="tool-chip" @click="appendDraftItem">+ 加一题</button>
        </div>
        <div class="dlg-qa-list">
          <div v-for="(draft, i) in recordForm.items" :key="i" class="dlg-qa-card">
            <div class="dlg-qa-card-top">
              <span class="mono">题 {{ i + 1 }}</span>
              <div class="dlg-ts-wrap">
                <span class="ts-label">录音时间点</span>
                <el-input v-model="draft.tsText" placeholder="如 02:30" size="small" style="width: 90px" />
                <button v-if="recordForm.items.length > 1" type="button" class="row-action danger" @click="removeDraftItem(i)">删除</button>
              </div>
            </div>
            <el-input v-model="draft.questionText" placeholder="面试题目" />
            <el-input v-model="draft.userAnswer" type="textarea" :rows="3" placeholder="我的回答（可留空后续补充）" />
          </div>
        </div>
      </div>
      <template #footer>
        <el-button @click="recordDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="savingRecord" @click="submitRecordForm">
          {{ recordDialogMode === 'create' ? '保存记录' : '保存修改' }}
        </el-button>
      </template>
    </el-dialog>

    <!-- 弹窗 3：添加 / 编辑单题 -->
    <el-dialog
      v-model="itemDialogVisible"
      :title="itemDialogMode === 'add' ? '添加面试题目' : '编辑面试题目'"
      width="580px"
      destroy-on-close
      :close-on-click-modal="false"
    >
      <div class="dlg-form">
        <div class="form-row">
          <label class="form-label">面试题目 *</label>
          <el-input v-model="itemForm.questionText" type="textarea" :rows="2" placeholder="输入面试官提出的问题" />
        </div>
        <div class="form-row">
          <label class="form-label">我的回答</label>
          <el-input v-model="itemForm.userAnswer" type="textarea" :rows="5" placeholder="输入当时的回答或复盘整理后的回答" />
        </div>
        <div class="form-row">
          <div class="label-with-tools">
            <label class="form-label">对应录音时间点（可选，格式 mm:ss 或 hh:mm:ss）</label>
            <button v-if="activeRecord && activeRecord.hasAudio && audioCurrentTime > 0" type="button" class="tool-chip" @click="fillCurrentAudioTime">
              填入当前 {{ formatDuration(Math.floor(audioCurrentTime)) }}
            </button>
          </div>
          <el-input v-model="itemForm.tsText" placeholder="例如 04:15" style="width: 160px" />
        </div>
      </div>
      <template #footer>
        <el-button @click="itemDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="savingItem" @click="submitItemForm">保存题目</el-button>
      </template>
    </el-dialog>

    <!-- 弹窗 4：逐字稿一键拆题 -->
    <el-dialog
      v-model="parseDialogVisible"
      title="从逐字稿一键拆题"
      width="620px"
      destroy-on-close
      :close-on-click-modal="false"
    >
      <div class="dlg-form">
        <div class="label-with-tools">
          <label class="form-label">粘贴面试转写逐字稿或对话记录</label>
          <div class="tool-chip-group">
            <button type="button" class="tool-chip" :disabled="ocrLoading" @click="triggerOcrPick('parse')">
              {{ ocrLoading ? 'OCR 识别中…' : '图片/PDF OCR' }}
            </button>
            <button type="button" class="tool-chip" :class="{ active: isDictating }" @click="toggleDictation('parse')">
              {{ isDictating ? '停止语音听写' : '实时语音听写' }}
            </button>
          </div>
        </div>
        <el-input
          v-model="parseForm.transcriptText"
          type="textarea"
          :rows="8"
          placeholder="支持任意对话逐字稿、SRT/VTT 字幕内容，或「问：.../答：...」格式。系统将自动识别每道题与你的回答。"
        />
        <div class="parse-options">
          <el-checkbox v-model="parseForm.replaceExisting">替换当前已有题目（不勾选则追加在末尾）</el-checkbox>
          <el-checkbox v-model="parseForm.autoAnalyze">拆题后立即 AI 分析（十分制打分）</el-checkbox>
        </div>
      </div>
      <template #footer>
        <el-button @click="parseDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="parsing" @click="submitParseTranscript">开始拆题</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, computed, onMounted, onUnmounted } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  Search, Plus, Upload, Edit, Delete, MagicStick, Loading, Microphone, Document
} from '@element-plus/icons-vue'
import dayjs from 'dayjs'
import {
  getMyInterviews,
  getInterviewDetail,
  deleteInterviewSession,
  getInterviewRecordings,
  fetchInterviewRecordingBlob
} from '@/api/interview.js'
import {
  getBibleStats,
  listBibleRecords,
  getBibleDetail,
  createBibleRecord,
  updateBibleRecord,
  deleteBibleRecord,
  addBibleItem,
  updateBibleItem,
  deleteBibleItem,
  analyzeBibleRecord,
  analyzeBibleItem,
  parseBibleTranscript,
  uploadBibleAudio,
  deleteBibleAudio,
  importBibleFromAudio,
  fetchBibleAudioBlob,
  recognizeOcrFile
} from '@/api/interviewBible.js'

const router = useRouter()
const route = useRoute()
const isLoggedIn = ref(!!sessionStorage.getItem('token'))
const roundOptions = ['一面', '二面', '三面', '终面', 'HR面', '加面', '模拟复盘']

const stats = ref({
  totalRecords: 0,
  realCount: 0,
  mockCount: 0,
  analyzedRecords: 0,
  totalQuestions: 0,
  analyzedQuestions: 0,
  audioCount: 0,
  avgOverallScore: null
})
const records = ref([])
const mockSessions = ref([])
const listLoading = ref(false)
const detailLoading = ref(false)
const activeRecord = ref(null)
const activeSession = ref(null)
const sessionRecordings = ref([])
const playingRecId = ref(null)
const playingRecActiveId = ref(null)
const playingRecBlobUrl = ref('')
const convertingSession = ref(false)

const keyword = ref('')
const categoryFilter = ref('all')
const filterMode = ref('all')

const analyzing = ref(false)
const itemAnalyzingId = ref(null)

// Audio player state
const audioEl = ref(null)
const attachAudioInput = ref(null)
const audioBlobUrl = ref('')
const audioLoading = ref(false)
const audioError = ref('')
const audioDuration = ref(0)
const audioCurrentTime = ref(0)
const playbackRate = ref(1)

// Import dialog
const importVisible = ref(false)
const importing = ref(false)
const importAudioInput = ref(null)
const importTranscriptInput = ref(null)
const importForm = ref(emptyImportForm())

// Create/Edit record dialog
const recordDialogVisible = ref(false)
const recordDialogMode = ref('create')
const savingRecord = ref(false)
const recordForm = ref(emptyRecordForm())

// Item dialog
const itemDialogVisible = ref(false)
const itemDialogMode = ref('add')
const savingItem = ref(false)
const editingItemId = ref(null)
const itemForm = ref({ questionText: '', userAnswer: '', tsText: '' })

// Parse transcript dialog
const parseDialogVisible = ref(false)
const parsing = ref(false)
const parseForm = ref({ transcriptText: '', replaceExisting: false, autoAnalyze: true })

// Browser Web Speech dictation + RapidOCR picker
let recognition = null
const isDictating = ref(false)
const dictationTarget = ref('import')
const ocrFileInputRef = ref(null)
const ocrLoading = ref(false)
const ocrTarget = ref('import')

function triggerOcrPick(target) {
  ocrTarget.value = target
  if (ocrFileInputRef.value) {
    ocrFileInputRef.value.value = ''
    ocrFileInputRef.value.click()
  }
}

async function handleOcrFilePicked(e) {
  const file = e.target.files?.[0]
  if (!file) return
  ocrLoading.value = true
  try {
    const res = await recognizeOcrFile(file)
    if (res && res.code === 200 && res.data?.text) {
      const txt = res.data.text.trim()
      if (ocrTarget.value === 'import') {
        importForm.value.transcriptText = (importForm.value.transcriptText + '\n' + txt).trim()
      } else {
        parseForm.value.transcriptText = (parseForm.value.transcriptText + '\n' + txt).trim()
      }
      ElMessage.success(`RapidOCR 识别成功（共 ${res.data.lineCount || 0} 行），已填入文本框`)
    } else {
      ElMessage.error(res?.msg || 'OCR 未能识别出文字')
    }
  } catch (err) {
    ElMessage.error('OCR 识别失败，请检查文件格式（支持图片或 PDF）')
  } finally {
    ocrLoading.value = false
  }
}

const items = computed(() => activeRecord.value?.items || [])
const hasAnyItems = computed(() => items.value.length > 0)
const analyzedItemCount = computed(() => items.value.filter(i => i.score != null).length)

const totalAllCount = computed(() => Number(stats.value.totalRecords || 0) + mockSessions.value.length)
const totalMockCount = computed(() => Number(stats.value.mockCount || 0) + mockSessions.value.length)
const mockAudioCount = computed(() => mockSessions.value.filter(s => Number(s.recordingCount || 0) > 0).length)
const totalAudioCount = computed(() => Number(stats.value.audioCount || 0) + mockAudioCount.value)

const combinedEntries = computed(() => {
  const list = []
  for (const r of records.value) {
    list.push({
      key: `bible-${r.id}`,
      source: 'bible',
      id: r.id,
      category: r.category === 'mock' ? 'mock' : 'real',
      title: r.title,
      metaLine: [r.company, r.position, r.roundStage].filter(Boolean).join(' · '),
      countLabel: `${r.itemCount || 0} 题`,
      hasAudio: !!r.hasAudio,
      sortTime: r.interviewDate || r.createTime || '',
      raw: r
    })
  }
  const kw = keyword.value.trim().toLowerCase()
  if (categoryFilter.value === 'all' || categoryFilter.value === 'mock') {
    for (const s of mockSessions.value) {
      if (filterMode.value === 'analyzed' && s.status !== 2) continue
      if (filterMode.value === 'audio' && !(Number(s.recordingCount || 0) > 0)) continue
      if (kw) {
        const hay = `${s.targetJob || ''} ${s.companyTarget || ''} ${s.report?.offerDecision || ''}`.toLowerCase()
        if (!hay.includes(kw)) continue
      }
      list.push({
        key: `session-${s.id}`,
        source: 'session',
        id: s.id,
        category: 'mock',
        title: s.targetJob || 'AI 模拟面试',
        metaLine: [s.companyTarget, `轮次 ${s.currentTurn || 0}/${s.totalTurns || 0}`].filter(Boolean).join(' · '),
        countLabel: s.report?.offerDecision ? s.report.offerDecision : `${s.currentTurn || 0} 轮`,
        hasAudio: Number(s.recordingCount || 0) > 0,
        sortTime: s.createTime || '',
        raw: s
      })
    }
  }
  return list.sort((a, b) => String(b.sortTime).localeCompare(String(a.sortTime)))
})

function sessionStatusLabel(status) {
  if (status === 2) return '已完成'
  if (status === 3) return '已终止'
  return '进行中'
}

function isEntryActive(entry) {
  if (entry.source === 'bible') {
    return activeRecord.value && activeRecord.value.id === entry.id
  }
  return activeSession.value && activeSession.value.id === entry.id
}

async function selectEntry(entry) {
  if (entry.source === 'bible') {
    activeSession.value = null
    sessionRecordings.value = []
    revokePlayingRecBlob()
    await selectRecord(entry.id)
  } else {
    activeRecord.value = null
    revokeAudioBlob()
    await selectMockSession(entry.id)
  }
}

function revokePlayingRecBlob() {
  if (playingRecBlobUrl.value) {
    URL.revokeObjectURL(playingRecBlobUrl.value)
    playingRecBlobUrl.value = ''
  }
  playingRecActiveId.value = null
  playingRecId.value = null
}

async function selectMockSession(sessionId) {
  detailLoading.value = true
  revokePlayingRecBlob()
  sessionRecordings.value = []
  try {
    const [detailRes, recRes] = await Promise.all([
      getInterviewDetail(sessionId),
      getInterviewRecordings(sessionId).catch(() => null)
    ])
    if (detailRes && detailRes.code === 200 && detailRes.data) {
      activeSession.value = detailRes.data
    }
    if (recRes && recRes.code === 200 && Array.isArray(recRes.data)) {
      sessionRecordings.value = recRes.data
    }
  } finally {
    detailLoading.value = false
  }
}

function openSessionRoomOrReport(session) {
  if (session.status === 2) {
    router.push({ name: 'interviewReport', params: { id: session.id } })
  } else {
    router.push({ name: 'interviewRoom', params: { id: session.id } })
  }
}

async function playSessionRecording(rec) {
  playingRecId.value = rec.id
  try {
    const blob = await fetchInterviewRecordingBlob(rec.id)
    revokePlayingRecBlob()
    playingRecBlobUrl.value = URL.createObjectURL(blob)
    playingRecActiveId.value = rec.id
  } catch (e) {
    ElMessage.error(e?.message || '加载录音失败')
  } finally {
    playingRecId.value = null
  }
}

async function downloadSessionRecording(rec) {
  try {
    const blob = await fetchInterviewRecordingBlob(rec.id, { download: true })
    const url = URL.createObjectURL(blob)
    const a = document.createElement('a')
    a.href = url
    a.download = rec.title || rec.originalName || 'interview_recording.webm'
    document.body.appendChild(a)
    a.click()
    a.remove()
    URL.revokeObjectURL(url)
  } catch (e) {
    ElMessage.error(e?.message || '下载录音失败')
  }
}

async function handleDeleteMockSession(session) {
  try {
    await ElMessageBox.confirm(
      `确定彻底删除【${session.targetJob}】的永久模拟面试档案吗？删除后关联问答与录音将不可恢复。`,
      '删除模拟面试记录',
      { type: 'warning', confirmButtonText: '确定删除', cancelButtonText: '取消' }
    )
    const res = await deleteInterviewSession(session.id)
    if (res && res.code === 200) {
      ElMessage.success('已删除该模拟面试档案')
      activeSession.value = null
      sessionRecordings.value = []
      revokePlayingRecBlob()
      await loadRecords(false)
    } else {
      ElMessage.error(res?.msg || '删除失败')
    }
  } catch (e) {
    // 取消
  }
}

async function convertSessionToBible(session) {
  const turns = (session.turns || []).filter(t => t.question)
  if (!turns.length) {
    ElMessage.warning('该场次暂无可导入的问答轮次')
    return
  }
  const expectedTitle = `${session.targetJob}（考场复盘）`
  const sessionTimeTag = session.createTime ? dayjs(session.createTime).format('YYYY-MM-DD HH:mm') : ''
  const existing = records.value.find(
    r => r.category === 'mock' && r.title === expectedTitle
      && (!sessionTimeTag || formatDateTime(r.interviewDate || r.createTime) === sessionTimeTag)
  )
  if (existing) {
    activeSession.value = null
    sessionRecordings.value = []
    revokePlayingRecBlob()
    await selectRecord(existing.id)
    ElMessage.info('该场次已导入过宝典复盘，已为您直接定位到对应记录')
    return
  }
  convertingSession.value = true
  try {
    const payload = {
      title: expectedTitle,
      company: session.companyTarget || '',
      position: session.targetJob || '',
      roundStage: '模拟复盘',
      category: 'mock',
      interviewDate: session.createTime ? dayjs(session.createTime).format('YYYY-MM-DDTHH:mm:ss') : null,
      tags: '全真考场,模拟面试',
      notes: session.report ? `原考场评定：${session.report.offerDecision} · ${session.report.levelMatch}（${session.score ?? '—'}/100）` : '',
      items: turns.map((t, idx) => ({
        sortOrder: idx + 1,
        questionText: t.question,
        userAnswer: t.userAnswer || ''
      }))
    }
    const created = await createBibleRecord(payload)
    if (created && created.code === 200 && created.data?.id) {
      const analyzed = await analyzeBibleRecord(created.data.id)
      const finalRec = (analyzed && analyzed.code === 200 && analyzed.data) ? analyzed.data : created.data
      const hasRecs = sessionRecordings.value.length > 0
      activeSession.value = null
      sessionRecordings.value = []
      revokePlayingRecBlob()
      activeRecord.value = finalRec
      const recTip = hasRecs ? '（原考场录音仍永久保留在考场档案中）' : ''
      ElMessage.success(`已转存至模拟面试并完成十分制 AI 分析：${formatScore(finalRec.overallScore)} / 10${recTip}`)
      await Promise.all([loadRecords(true), loadStats()])
    }
  } finally {
    convertingSession.value = false
  }
}

function emptyImportForm() {
  return {
    audioFile: null,
    transcriptFile: null,
    durationSeconds: 0,
    title: '',
    company: '',
    position: '',
    roundStage: '',
    category: categoryFilter.value === 'mock' ? 'mock' : 'real',
    interviewDate: dayjs().format('YYYY-MM-DD HH:mm:ss'),
    transcriptText: '',
    autoAnalyze: true
  }
}

function emptyRecordForm() {
  return {
    title: '',
    company: '',
    position: '',
    roundStage: '',
    category: categoryFilter.value === 'mock' ? 'mock' : 'real',
    interviewDate: dayjs().format('YYYY-MM-DDTHH:mm:ss'),
    tags: '',
    notes: '',
    items: [{ id: null, questionText: '', userAnswer: '', tsText: '' }]
  }
}

function goLogin() {
  router.push(`/login?redirect=${encodeURIComponent('/interviewBible/index')}`)
}

function goMockInterview() {
  router.push({ name: 'interviewIndex' })
}

function formatScore(val) {
  if (val == null || Number.isNaN(Number(val))) return '—'
  return Number(val).toFixed(1)
}

function scoreToneClass(val) {
  if (val == null) return ''
  const n = Number(val)
  if (n >= 8.0) return 'tone-high'
  if (n >= 6.0) return 'tone-mid'
  if (n >= 4.0) return 'tone-warn'
  return 'tone-low'
}

function verdictToneClass(verdict) {
  if (verdict === '优秀') return 'v-high'
  if (verdict === '良好') return 'v-mid'
  if (verdict === '一般') return 'v-warn'
  return 'v-low'
}

function formatDateTime(val) {
  if (!val) return '—'
  const d = dayjs(val)
  return d.isValid() ? d.format('YYYY-MM-DD HH:mm') : String(val).replace('T', ' ').slice(0, 16)
}

function formatDateTimeShort(val) {
  if (!val) return '—'
  const d = dayjs(val)
  return d.isValid() ? d.format('MM-DD HH:mm') : String(val).replace('T', ' ').slice(5, 16)
}

function formatDuration(sec) {
  const s = Math.max(0, Math.round(Number(sec) || 0))
  const h = Math.floor(s / 3600)
  const m = Math.floor((s % 3600) / 60)
  const r = s % 60
  if (h > 0) return `${h}:${String(m).padStart(2, '0')}:${String(r).padStart(2, '0')}`
  return `${String(m).padStart(2, '0')}:${String(r).padStart(2, '0')}`
}

function formatBytes(bytes) {
  const n = Number(bytes) || 0
  if (n < 1024) return `${n} B`
  if (n < 1024 * 1024) return `${(n / 1024).toFixed(1)} KB`
  return `${(n / 1024 / 1024).toFixed(1)} MB`
}

function formatModelLabel(model) {
  if (!model) return 'AI 评审'
  if (model === 'rule-fallback') return '离线规则兜底'
  return `大模型 ${model}`
}

function parseTsText(tsText) {
  if (!tsText || !tsText.trim()) return null
  const parts = tsText.trim().split(':').map(p => Number(p))
  if (parts.some(n => Number.isNaN(n) || n < 0)) return null
  if (parts.length === 1) return Math.round(parts[0])
  if (parts.length === 2) return Math.round(parts[0] * 60 + parts[1])
  if (parts.length === 3) return Math.round(parts[0] * 3600 + parts[1] * 60 + parts[2])
  return null
}

function revokeAudioBlob() {
  if (audioBlobUrl.value) {
    URL.revokeObjectURL(audioBlobUrl.value)
    audioBlobUrl.value = ''
  }
  audioError.value = ''
  audioDuration.value = 0
  audioCurrentTime.value = 0
}

async function loadStats() {
  if (!isLoggedIn.value) return
  try {
    const res = await getBibleStats()
    if (res && res.code === 200 && res.data) {
      stats.value = res.data
    }
  } catch (e) {
    // 忽略统计静默失败
  }
}

async function loadRecords(keepSelection = false) {
  if (!isLoggedIn.value) return
  listLoading.value = true
  try {
    const params = {
      pageNum: 1,
      pageSize: 50,
      keyword: keyword.value.trim() || undefined,
      category: categoryFilter.value !== 'all' ? categoryFilter.value : undefined,
      analyzedOnly: filterMode.value === 'analyzed' ? true : undefined,
      hasAudio: filterMode.value === 'audio' ? true : undefined
    }
    const [bibleRes, mockRes] = await Promise.all([
      listBibleRecords(params),
      getMyInterviews({ pageNum: 1, pageSize: 50 }).catch(() => null)
    ])
    if (bibleRes && bibleRes.code === 200) {
      records.value = bibleRes.rows || []
    }
    if (mockRes && Array.isArray(mockRes.rows)) {
      mockSessions.value = mockRes.rows
    }
    const list = combinedEntries.value
    const keepBible = keepSelection && activeRecord.value && list.some(e => e.source === 'bible' && e.id === activeRecord.value.id)
    const keepMock = keepSelection && activeSession.value && list.some(e => e.source === 'session' && e.id === activeSession.value.id)
    if (!keepBible && !keepMock) {
      if (list.length > 0) {
        await selectEntry(list[0])
      } else {
        activeRecord.value = null
        activeSession.value = null
        sessionRecordings.value = []
        revokeAudioBlob()
        revokePlayingRecBlob()
      }
    }
  } finally {
    listLoading.value = false
  }
}

function switchCategory(cat) {
  categoryFilter.value = cat
  loadRecords(false)
}

function switchFilter(mode) {
  filterMode.value = mode
  loadRecords(false)
}

async function selectRecord(id) {
  detailLoading.value = true
  revokeAudioBlob()
  try {
    const res = await getBibleDetail(id)
    if (res && res.code === 200 && res.data) {
      activeRecord.value = res.data
      if (res.data.hasAudio) {
        loadAudioBlob(res.data.id)
      }
    }
  } finally {
    detailLoading.value = false
  }
}

async function loadAudioBlob(recordId) {
  audioLoading.value = true
  audioError.value = ''
  try {
    const blob = await fetchBibleAudioBlob(recordId)
    if (activeRecord.value?.id !== recordId) return
    revokeAudioBlob()
    audioBlobUrl.value = URL.createObjectURL(blob)
  } catch (e) {
    audioError.value = e?.message || '音频加载失败，请重试'
  } finally {
    audioLoading.value = false
  }
}

function onAudioMetadata() {
  if (audioEl.value && Number.isFinite(audioEl.value.duration)) {
    audioDuration.value = Math.round(audioEl.value.duration)
    audioEl.value.playbackRate = playbackRate.value
  }
}

function onAudioTimeUpdate() {
  if (audioEl.value) {
    audioCurrentTime.value = audioEl.value.currentTime || 0
  }
}

function applyPlaybackRate() {
  if (audioEl.value) {
    audioEl.value.playbackRate = playbackRate.value
  }
}

function seekAudio(sec) {
  if (!audioEl.value) return
  audioEl.value.currentTime = Math.max(0, sec)
  audioEl.value.play().catch(() => {})
}

async function handleDownloadAudio() {
  if (!activeRecord.value?.id) return
  try {
    const blob = await fetchBibleAudioBlob(activeRecord.value.id, { download: true })
    const url = URL.createObjectURL(blob)
    const a = document.createElement('a')
    a.href = url
    a.download = activeRecord.value.audioOriginalName || `${activeRecord.value.title}.webm`
    document.body.appendChild(a)
    a.click()
    a.remove()
    URL.revokeObjectURL(url)
  } catch (e) {
    ElMessage.error(e?.message || '下载失败')
  }
}

function triggerAttachAudio() {
  if (attachAudioInput.value) {
    attachAudioInput.value.value = ''
    attachAudioInput.value.click()
  }
}

function detectAudioFileDuration(file) {
  return new Promise((resolve) => {
    const tmpUrl = URL.createObjectURL(file)
    const audio = new Audio()
    const done = (val) => {
      URL.revokeObjectURL(tmpUrl)
      resolve(Number.isFinite(val) && val > 0 ? Math.round(val) : 0)
    }
    audio.preload = 'metadata'
    audio.onloadedmetadata = () => done(audio.duration)
    audio.onerror = () => done(0)
    audio.src = tmpUrl
    setTimeout(() => done(0), 3500)
  })
}

async function handleAttachAudioChange(e) {
  const file = e.target.files?.[0]
  if (!file || !activeRecord.value?.id) return
  const dur = await detectAudioFileDuration(file)
  ElMessage.info('正在上传并永久绑定录音…')
  try {
    const res = await uploadBibleAudio(activeRecord.value.id, file, dur)
    if (res && res.code === 200 && res.data) {
      activeRecord.value = res.data
      ElMessage.success('录音已绑定到当前面试记录')
      loadAudioBlob(res.data.id)
      loadRecords(true)
      loadStats()
    } else {
      ElMessage.error(res?.msg || '录音上传失败')
    }
  } catch (err) {
    ElMessage.error('录音上传失败，请检查格式或大小')
  }
}

async function handleDeleteAudio() {
  if (!activeRecord.value?.id) return
  try {
    await ElMessageBox.confirm('确定移除本场绑定的录音文件吗？移除后不可恢复。', '移除录音', {
      type: 'warning',
      confirmButtonText: '移除',
      cancelButtonText: '取消'
    })
    const res = await deleteBibleAudio(activeRecord.value.id)
    if (res && res.code === 200) {
      activeRecord.value = {
        ...activeRecord.value,
        hasAudio: false,
        audioFileName: null,
        audioOriginalName: null,
        audioFileSize: 0,
        audioDurationSeconds: 0,
        audioUploadedAt: null
      }
      revokeAudioBlob()
      ElMessage.success('已移除录音')
      loadRecords(true)
      loadStats()
    }
  } catch (e) {
    // 取消
  }
}

// === AI 分析（十分制总分 + 逐题打分） ===
async function handleAnalyzeRecord() {
  if (!activeRecord.value?.id) return
  if (!items.value.length) {
    ElMessage.warning('请先添加至少一道面试题目及回答，再点击 AI 分析')
    return
  }
  analyzing.value = true
  try {
    const res = await analyzeBibleRecord(activeRecord.value.id)
    if (res && res.code === 200 && res.data) {
      activeRecord.value = res.data
      const label = res.data.aiModel === 'rule-fallback' ? '（离线规则兜底）' : ''
      ElMessage.success(`AI 分析完成${label}：总分 ${formatScore(res.data.overallScore)} / 10`)
      await Promise.all([loadRecords(true), loadStats()])
    } else {
      ElMessage.error(res?.msg || 'AI 分析失败')
    }
  } catch (e) {
    ElMessage.error(e?.message || 'AI 分析超时或失败，请稍后重试')
  } finally {
    analyzing.value = false
  }
}

async function handleAnalyzeSingleItem(item) {
  itemAnalyzingId.value = item.id
  try {
    const res = await analyzeBibleItem(item.id)
    if (res && res.code === 200 && res.data?.item) {
      const updated = res.data.item
      const list = activeRecord.value.items || []
      const idx = list.findIndex(x => x.id === updated.id)
      if (idx >= 0) list[idx] = updated
      if (res.data.overallScore != null) {
        activeRecord.value.overallScore = res.data.overallScore
      }
      activeRecord.value.aiModel = res.data.aiModel || activeRecord.value.aiModel
      ElMessage.success(`单题已重评：${formatScore(updated.score)} / 10（${updated.verdict}）`)
      await Promise.all([loadRecords(true), loadStats()])
    }
  } finally {
    itemAnalyzingId.value = null
  }
}

// === 上传录音一键导入 ===
function openImportDialog() {
  stopDictation()
  importForm.value = emptyImportForm()
  importVisible.value = true
}

async function onImportAudioPicked(e) {
  const file = e.target.files?.[0]
  if (!file) return
  importForm.value.audioFile = file
  if (!importForm.value.title) {
    importForm.value.title = file.name.replace(/\.[^.]+$/, '')
  }
  importForm.value.durationSeconds = await detectAudioFileDuration(file)
}

function onImportTranscriptPicked(e) {
  const file = e.target.files?.[0]
  if (!file) return
  importForm.value.transcriptFile = file
}

async function submitImport() {
  const f = importForm.value
  if (!f.audioFile && !f.transcriptFile && !f.transcriptText.trim()) {
    ElMessage.warning('请至少选择一段录音文件，或上传/粘贴转写逐字稿')
    return
  }
  importing.value = true
  try {
    const fd = new FormData()
    if (f.audioFile) fd.append('file', f.audioFile)
    if (f.transcriptFile) fd.append('transcriptFile', f.transcriptFile)
    if (f.transcriptText.trim()) fd.append('transcriptText', f.transcriptText.trim())
    fd.append('transcriptSource', isDictating.value ? 'browser_speech' : 'manual_paste')
    if (f.durationSeconds > 0) fd.append('durationSeconds', String(f.durationSeconds))
    if (f.title.trim()) fd.append('title', f.title.trim())
    if (f.company.trim()) fd.append('company', f.company.trim())
    if (f.position.trim()) fd.append('position', f.position.trim())
    if (f.roundStage) fd.append('roundStage', f.roundStage)
    if (f.category) fd.append('category', f.category)
    if (f.interviewDate) fd.append('interviewDate', f.interviewDate)
    fd.append('autoAnalyze', f.autoAnalyze ? 'true' : 'false')

    stopDictation()
    const res = await importBibleFromAudio(fd)
    if (res && res.code === 200 && res.data?.record) {
      importVisible.value = false
      const rec = res.data.record
      const extracted = res.data.extractedCount || 0
      const sttMsg = res.data.sttMessage || ''
      if (extracted > 0) {
        ElMessage.success(`导入成功，提取 ${extracted} 道题目${res.data.analyzed ? `，总分 ${formatScore(rec.overallScore)} / 10` : ''}`)
      } else {
        ElMessage.warning(sttMsg || '录音已保存；暂无转写文本，可点击「逐字稿拆题」或手动添加题目')
      }
      await loadRecords(false)
      await selectRecord(rec.id)
      await loadStats()
    } else {
      ElMessage.error(res?.msg || '导入失败')
    }
  } catch (e) {
    ElMessage.error('导入请求失败，请检查文件格式与网络')
  } finally {
    importing.value = false
  }
}

// === 新增 / 编辑记录 ===
function openCreateRecordDialog() {
  recordDialogMode.value = 'create'
  recordForm.value = emptyRecordForm()
  recordDialogVisible.value = true
}

function openEditRecordDialog() {
  if (!activeRecord.value) return
  const r = activeRecord.value
  recordDialogMode.value = 'edit'
  recordForm.value = {
    title: r.title || '',
    company: r.company || '',
    position: r.position || '',
    roundStage: r.roundStage || '',
    category: r.category === 'mock' ? 'mock' : 'real',
    interviewDate: r.interviewDate ? dayjs(r.interviewDate).format('YYYY-MM-DDTHH:mm:ss') : dayjs().format('YYYY-MM-DDTHH:mm:ss'),
    tags: r.tags || '',
    notes: r.notes || '',
    items: (r.items || []).map(it => ({
      id: it.id,
      questionText: it.questionText || '',
      userAnswer: it.userAnswer || '',
      tsText: it.timestampSec != null ? formatDuration(it.timestampSec) : ''
    }))
  }
  if (!recordForm.value.items.length) {
    recordForm.value.items.push({ id: null, questionText: '', userAnswer: '', tsText: '' })
  }
  recordDialogVisible.value = true
}

function appendDraftItem() {
  recordForm.value.items.push({ id: null, questionText: '', userAnswer: '', tsText: '' })
}

function removeDraftItem(idx) {
  recordForm.value.items.splice(idx, 1)
}

async function submitRecordForm() {
  if (!recordForm.value.title.trim()) {
    ElMessage.warning('请填写场次标题')
    return
  }
  savingRecord.value = true
  try {
    const payload = {
      title: recordForm.value.title.trim(),
      company: recordForm.value.company.trim(),
      position: recordForm.value.position.trim(),
      roundStage: recordForm.value.roundStage,
      category: recordForm.value.category || 'real',
      interviewDate: recordForm.value.interviewDate || null,
      tags: recordForm.value.tags.trim(),
      notes: recordForm.value.notes.trim(),
      items: recordForm.value.items
        .filter(d => d.questionText && d.questionText.trim())
        .map((d, idx) => ({
          id: d.id || undefined,
          sortOrder: idx + 1,
          questionText: d.questionText.trim(),
          userAnswer: (d.userAnswer || '').trim(),
          timestampSec: parseTsText(d.tsText)
        }))
    }
    const res = recordDialogMode.value === 'create'
      ? await createBibleRecord(payload)
      : await updateBibleRecord(activeRecord.value.id, payload)
    if (res && res.code === 200 && res.data) {
      recordDialogVisible.value = false
      activeRecord.value = res.data
      ElMessage.success(recordDialogMode.value === 'create' ? '已新增面试记录' : '已保存修改')
      await Promise.all([loadRecords(true), loadStats()])
    }
  } finally {
    savingRecord.value = false
  }
}

async function handleDeleteRecord() {
  if (!activeRecord.value?.id) return
  try {
    await ElMessageBox.confirm(`确定删除「${activeRecord.value.title}」及其全部题目和绑定录音吗？`, '删除面试记录', {
      type: 'warning',
      confirmButtonText: '删除',
      cancelButtonText: '取消'
    })
    const res = await deleteBibleRecord(activeRecord.value.id)
    if (res && res.code === 200) {
      ElMessage.success('已删除面试记录')
      activeRecord.value = null
      revokeAudioBlob()
      await Promise.all([loadRecords(false), loadStats()])
    }
  } catch (e) {
    // 取消
  }
}

// === 单题 CRUD ===
function openAddItemDialog() {
  itemDialogMode.value = 'add'
  editingItemId.value = null
  itemForm.value = { questionText: '', userAnswer: '', tsText: '' }
  itemDialogVisible.value = true
}

function openEditItemDialog(item) {
  itemDialogMode.value = 'edit'
  editingItemId.value = item.id
  itemForm.value = {
    questionText: item.questionText || '',
    userAnswer: item.userAnswer || '',
    tsText: item.timestampSec != null ? formatDuration(item.timestampSec) : ''
  }
  itemDialogVisible.value = true
}

function fillCurrentAudioTime() {
  itemForm.value.tsText = formatDuration(Math.floor(audioCurrentTime.value || 0))
}

async function submitItemForm() {
  if (!itemForm.value.questionText.trim()) {
    ElMessage.warning('请填写面试题目')
    return
  }
  savingItem.value = true
  try {
    const payload = {
      questionText: itemForm.value.questionText.trim(),
      userAnswer: itemForm.value.userAnswer.trim(),
      timestampSec: parseTsText(itemForm.value.tsText)
    }
    const res = itemDialogMode.value === 'add'
      ? await addBibleItem(activeRecord.value.id, payload)
      : await updateBibleItem(editingItemId.value, payload)
    if (res && res.code === 200) {
      itemDialogVisible.value = false
      ElMessage.success(itemDialogMode.value === 'add' ? '已添加题目' : '已保存题目')
      await selectRecord(activeRecord.value.id)
      await Promise.all([loadRecords(true), loadStats()])
    }
  } finally {
    savingItem.value = false
  }
}

async function handleDeleteItem(item) {
  try {
    await ElMessageBox.confirm('确定删除这道面试题吗？', '删除题目', {
      type: 'warning',
      confirmButtonText: '删除',
      cancelButtonText: '取消'
    })
    const res = await deleteBibleItem(item.id)
    if (res && res.code === 200) {
      ElMessage.success('已删除题目')
      await selectRecord(activeRecord.value.id)
      await Promise.all([loadRecords(true), loadStats()])
    }
  } catch (e) {
    // 取消
  }
}

// === 逐字稿拆题 ===
function openParseDialog() {
  stopDictation()
  parseForm.value = {
    transcriptText: activeRecord.value?.transcriptText || '',
    replaceExisting: false,
    autoAnalyze: true
  }
  parseDialogVisible.value = true
}

async function submitParseTranscript() {
  if (!parseForm.value.transcriptText.trim()) {
    ElMessage.warning('请先粘贴或听写逐字稿文本')
    return
  }
  parsing.value = true
  try {
    stopDictation()
    const res = await parseBibleTranscript(activeRecord.value.id, {
      transcriptText: parseForm.value.transcriptText.trim(),
      transcriptSource: 'manual_paste',
      replaceExisting: parseForm.value.replaceExisting,
      autoAnalyze: parseForm.value.autoAnalyze
    })
    if (res && res.code === 200 && res.data) {
      parseDialogVisible.value = false
      activeRecord.value = res.data
      ElMessage.success(`拆题完成，当前共 ${res.data.itemCount || 0} 道题`)
      await Promise.all([loadRecords(true), loadStats()])
    } else {
      ElMessage.error(res?.msg || '拆题失败')
    }
  } finally {
    parsing.value = false
  }
}

// === 浏览器原生语音听写 ===
function toggleDictation(target) {
  if (isDictating.value) {
    stopDictation()
    return
  }
  const SR = window.SpeechRecognition || window.webkitSpeechRecognition
  if (!SR) {
    ElMessage.warning('当前浏览器不支持实时语音听写，建议使用 Chrome / Edge 或直接粘贴文字')
    return
  }
  dictationTarget.value = target
  recognition = new SR()
  recognition.lang = 'zh-CN'
  recognition.continuous = true
  recognition.interimResults = false
  recognition.onresult = (event) => {
    let text = ''
    for (let i = event.resultIndex; i < event.results.length; i++) {
      if (event.results[i].isFinal) {
        text += event.results[i][0].transcript
      }
    }
    if (!text) return
    if (dictationTarget.value === 'import') {
      importForm.value.transcriptText = (importForm.value.transcriptText + '\n' + text).trim()
    } else {
      parseForm.value.transcriptText = (parseForm.value.transcriptText + '\n' + text).trim()
    }
  }
  recognition.onend = () => {
    isDictating.value = false
  }
  recognition.onerror = () => {
    isDictating.value = false
  }
  try {
    recognition.start()
    isDictating.value = true
    ElMessage.success('已开启实时语音听写，请对着麦克风说话')
  } catch (e) {
    isDictating.value = false
  }
}

function stopDictation() {
  if (recognition) {
    try {
      recognition.stop()
    } catch (e) {
      // ignore
    }
    recognition = null
  }
  isDictating.value = false
}

onMounted(() => {
  const qCat = route.query.category
  if (qCat === 'mock' || qCat === 'real' || qCat === 'all') {
    categoryFilter.value = qCat
  }
  if (isLoggedIn.value) {
    loadStats()
    loadRecords(false)
  }
})

onUnmounted(() => {
  stopDictation()
  revokeAudioBlob()
  revokePlayingRecBlob()
})
</script>

<style scoped lang="scss">
.bible-page {
  min-height: calc(100vh - 80px);
  background: var(--bg);
  color: var(--ink);
  padding-bottom: 56px;
}

.bible-wrap {
  max-width: 1260px;
  margin: 0 auto;
  padding: 0 24px;
}

/* 顶部编辑感页头 */
.bible-hero {
  padding: 28px 0 20px;
  border-bottom: 1px solid var(--line);
  background: var(--bg);
}

.bible-hero-top {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 20px;
  flex-wrap: wrap;
}

.bible-title {
  margin: 0;
  font-family: var(--display);
  font-size: 30px;
  font-weight: 700;
  letter-spacing: -0.025em;
  color: var(--ink);
  line-height: 1.15;
}

.bible-subtitle {
  margin: 8px 0 0;
  font-size: 14px;
  color: var(--ink-muted);
  max-width: 780px;
  line-height: 1.6;
}

.bible-hero-actions {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-shrink: 0;
}

.bible-stats-strip {
  display: flex;
  align-items: center;
  gap: 22px;
  margin-top: 20px;
  padding-top: 16px;
  border-top: 1px dashed var(--line-strong);
  flex-wrap: wrap;
}

.stat-item {
  display: inline-flex;
  align-items: baseline;
  gap: 8px;
}

.stat-val {
  font-size: 20px;
  font-weight: 700;
  color: var(--ink);
  font-variant-numeric: tabular-nums;
}

.stat-lbl {
  font-size: 12.5px;
  color: var(--ink-soft);
}

.stat-sep {
  width: 1px;
  height: 16px;
  background: var(--line);
}

/* 通用按钮 */
.btn-primary,
.btn-secondary,
.btn-analyze {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  height: 38px;
  padding: 0 16px;
  border-radius: 999px;
  font-size: 13.5px;
  font-weight: 600;
  cursor: pointer;
  transition: background-color 0.18s ease, border-color 0.18s ease, color 0.18s ease, transform 0.18s ease;
  white-space: nowrap;
  border: 1px solid transparent;

  &.compact {
    height: 32px;
    padding: 0 13px;
    font-size: 12.5px;
  }

  &:disabled {
    opacity: 0.65;
    cursor: not-allowed;
  }
}

.btn-primary {
  background: var(--ink);
  color: #FCFCFA;
  &:hover:not(:disabled) {
    background: var(--accent);
    transform: translateY(-1px);
  }
}

.btn-secondary {
  background: var(--surface);
  color: var(--ink);
  border-color: var(--line-strong);
  &:hover:not(:disabled) {
    border-color: var(--accent);
    color: var(--accent);
  }
}

.btn-analyze {
  background: var(--accent);
  color: #FCFCFA;
  height: 44px;
  padding: 0 22px;
  font-size: 14px;
  box-shadow: 0 6px 16px -8px rgba(36, 91, 99, 0.55);
  &:hover:not(:disabled) {
    background: var(--accent-hover);
    transform: translateY(-1px);
  }
}

/* 未登录面板 */
.bible-guest {
  padding-top: 40px;
}

.guest-panel {
  max-width: 760px;
  margin: 0 auto;
  padding: 40px 44px;
  border-radius: 16px;
  background: var(--surface);
  border: 1px solid var(--line-strong);
  box-shadow: var(--shadow);

  h2 {
    margin: 0 0 10px;
    font-size: 22px;
    font-weight: 700;
  }

  p {
    margin: 0 0 18px;
    color: var(--ink-muted);
    font-size: 14px;
    line-height: 1.7;
  }
}

.guest-points {
  margin: 0 0 26px;
  padding-left: 20px;
  list-style: disc;
  color: var(--ink);
  font-size: 13.5px;
  line-height: 2;

  li::marker {
    color: var(--accent);
  }
}

.guest-cta {
  padding: 0 24px;
  height: 42px;
}

/* 主工作区：左侧台账 + 右侧评阅台 */
.bible-workspace {
  display: grid;
  grid-template-columns: 316px minmax(0, 1fr);
  gap: 24px;
  padding-top: 24px;
  align-items: start;
}

.ledger-col {
  background: var(--surface);
  border: 1px solid var(--line);
  border-radius: 14px;
  overflow: hidden;
  position: sticky;
  top: 84px;
}

.ledger-search-box {
  padding: 14px;
  border-bottom: 1px solid var(--line);
}

.category-tabs {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 4px;
  padding: 3px;
  margin-bottom: 10px;
  border-radius: 10px;
  background: var(--bg);
  border: 1px solid var(--line);
}

.cat-tab {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 4px;
  padding: 5px 4px;
  border: none;
  border-radius: 7px;
  background: transparent;
  color: var(--ink-muted);
  font-size: 12px;
  font-weight: 500;
  cursor: pointer;
  white-space: nowrap;
  transition: background-color 0.16s ease, color 0.16s ease;

  span {
    font-size: 11px;
    opacity: 0.72;
  }

  &.active {
    background: var(--surface);
    color: var(--accent);
    font-weight: 600;
    box-shadow: 0 1px 2px rgba(24, 28, 32, 0.08);
  }
}

.cat-badge {
  display: inline-flex;
  align-items: center;
  padding: 1px 7px;
  border-radius: 999px;
  font-size: 11.5px;
  font-weight: 600;
  white-space: nowrap;

  &.is-real {
    background: var(--accent-soft);
    color: var(--accent);
  }
  &.is-mock {
    background: rgba(169, 110, 36, 0.12);
    color: #8F5B1B;
  }
}

.ledger-filters {
  display: flex;
  gap: 6px;
  margin-top: 10px;
}

.filter-pill {
  padding: 4px 11px;
  border-radius: 999px;
  border: 1px solid var(--line);
  background: transparent;
  color: var(--ink-muted);
  font-size: 12px;
  cursor: pointer;

  &.active {
    background: var(--accent-soft);
    border-color: var(--accent-line);
    color: var(--accent);
    font-weight: 600;
  }
}

.ledger-list {
  max-height: calc(100vh - 230px);
  overflow-y: auto;
  min-height: 220px;
}

.ledger-empty {
  padding: 36px 20px;
  text-align: center;
  color: var(--ink-soft);
  font-size: 13px;

  p {
    margin: 0 0 8px;
  }
}

.text-link {
  border: none;
  background: transparent;
  color: var(--accent);
  font-weight: 600;
  cursor: pointer;
  text-decoration: underline;
}

.ledger-row {
  display: block;
  width: 100%;
  text-align: left;
  padding: 14px 16px;
  background: transparent;
  border: none;
  border-bottom: 1px solid var(--line);
  border-left: 3px solid transparent;
  cursor: pointer;
  transition: background-color 0.16s ease, border-left-color 0.16s ease;

  &:last-child {
    border-bottom: none;
  }

  &:hover {
    background: var(--bg);
  }

  &.active {
    background: rgba(36, 91, 99, 0.06);
    border-left-color: var(--accent);
  }
}

.row-head {
  display: flex;
  justify-content: space-between;
  align-items: baseline;
  gap: 10px;
}

.row-title {
  font-size: 14px;
  font-weight: 600;
  color: var(--ink);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.row-score {
  font-size: 13px;
  font-weight: 700;
  flex-shrink: 0;
  &.is-pending {
    font-size: 11.5px;
    font-weight: 500;
    color: var(--ink-soft);
  }
}

.row-meta {
  margin-top: 4px;
  font-size: 12px;
  color: var(--ink-muted);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.row-foot {
  margin-top: 8px;
  display: flex;
  justify-content: space-between;
  align-items: center;
  font-size: 11.5px;
  color: var(--ink-soft);
}

.row-tags {
  display: inline-flex;
  align-items: center;
  gap: 8px;
}

.audio-dot {
  padding: 1px 6px;
  border-radius: 4px;
  background: var(--signal-soft);
  color: var(--signal);
  font-weight: 600;
}

/* 右侧工作台 */
.desk-col {
  background: var(--surface);
  border: 1px solid var(--line);
  border-radius: 16px;
  padding: 24px 28px 32px;
  min-height: 460px;
}

.desk-empty {
  padding: 72px 24px;
  text-align: center;
  h2 {
    margin: 0 0 10px;
    font-size: 20px;
    font-weight: 700;
  }
  p {
    margin: 0 auto 22px;
    max-width: 48ch;
    font-size: 14px;
    color: var(--ink-muted);
    line-height: 1.65;
  }
}

.desk-empty-actions {
  display: flex;
  justify-content: center;
  gap: 12px;
}

.desk-header {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 20px;
  flex-wrap: wrap;
}

.desk-title-block {
  min-width: 0;
  flex: 1;
}

.desk-title-row {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.desk-title {
  margin: 0;
  font-size: 22px;
  font-weight: 700;
  letter-spacing: -0.02em;
  color: var(--ink);
}

.stage-tag {
  padding: 2px 9px;
  border-radius: 999px;
  background: var(--surface-2);
  color: var(--ink-muted);
  font-size: 12px;
  font-weight: 600;
}

.perm-tag {
  padding: 2px 9px;
  border-radius: 999px;
  background: var(--signal-soft);
  color: var(--signal);
  font-size: 12px;
  font-weight: 600;
}

.session-rec-item {
  margin-top: 10px;
  padding-top: 10px;
  border-top: 1px dashed var(--line);
}

.desk-meta-row {
  margin-top: 8px;
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
  font-size: 13px;
  color: var(--ink-muted);
}

.tags-inline {
  color: var(--accent);
}

.desk-score-actions {
  display: flex;
  align-items: center;
  gap: 14px;
  flex-shrink: 0;
}

.overall-score-box {
  display: flex;
  align-items: baseline;
  gap: 3px;
  padding: 6px 14px;
  border-radius: 10px;
  background: var(--bg);
  border: 1px solid var(--line);

  .score-num {
    font-size: 24px;
    font-weight: 700;
    line-height: 1;
  }
  .score-denom {
    font-size: 12.5px;
    color: var(--ink-soft);
  }
  .score-cap {
    margin-left: 6px;
    font-size: 11.5px;
    color: var(--ink-muted);
  }
}

/* 辅助操作条 */
.desk-subbar {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-top: 16px;
  padding: 10px 0;
  border-top: 1px solid var(--line);
  border-bottom: 1px solid var(--line);
  flex-wrap: wrap;
  gap: 8px;
}

.subbar-left {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
}

.sub-btn {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  padding: 5px 10px;
  border-radius: 6px;
  border: 1px solid transparent;
  background: transparent;
  color: var(--ink-muted);
  font-size: 12.5px;
  cursor: pointer;

  &:hover {
    background: var(--surface-2);
    color: var(--ink);
  }
  &.danger:hover {
    background: rgba(180, 65, 60, 0.08);
    color: #B4413C;
  }
}

.hidden-input {
  display: none;
}

/* 绑定录音条 */
.audio-bar {
  margin-top: 16px;
  padding: 14px 16px;
  border-radius: 12px;
  background: var(--canvas-bg);
  border: 1px solid var(--line);
}

.audio-bar-top {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
}

.audio-info {
  display: flex;
  align-items: center;
  gap: 10px;
  min-width: 0;
  flex-wrap: wrap;
}

.audio-badge {
  padding: 2px 8px;
  border-radius: 4px;
  background: var(--accent-soft);
  color: var(--accent);
  font-size: 11.5px;
  font-weight: 600;
}

.audio-name {
  font-size: 13px;
  font-weight: 600;
  color: var(--ink);
  word-break: break-all;
}

.audio-specs,
.audio-time {
  font-size: 12px;
  color: var(--ink-soft);
}

.audio-actions {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.rate-select {
  height: 28px;
  padding: 0 6px;
  border-radius: 6px;
  border: 1px solid var(--line-strong);
  background: var(--surface);
  color: var(--ink);
  font-size: 12px;
}

.audio-player {
  width: 100%;
  height: 36px;
  margin-top: 10px;
}

.audio-hint {
  margin-top: 8px;
  font-size: 12.5px;
  color: var(--ink-muted);
  &.is-err {
    color: #B4413C;
  }
}

.audio-note {
  margin: 8px 0 0;
  font-size: 12.5px;
  color: #8A5A1A;
  line-height: 1.5;
}

.audio-empty-row {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 16px;
  flex-wrap: wrap;
}

.audio-empty-title {
  font-size: 13px;
  font-weight: 600;
  margin-right: 10px;
}

.audio-empty-sub {
  font-size: 12.5px;
  color: var(--ink-muted);
}

/* AI 总评 */
.overall-summary-box {
  margin-top: 16px;
  padding: 14px 18px;
  border-radius: 12px;
  background: rgba(36, 91, 99, 0.05);
  border-left: 3px solid var(--accent);
}

.summary-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
  margin-bottom: 6px;
  flex-wrap: wrap;
}

.summary-title {
  font-size: 13px;
  font-weight: 700;
  color: var(--accent);
}

.summary-meta {
  font-size: 11.5px;
  color: var(--ink-soft);
}

.summary-text {
  margin: 0;
  font-size: 13.5px;
  line-height: 1.7;
  color: var(--ink);
}

.record-notes-box {
  margin-top: 12px;
  font-size: 13px;
  color: var(--ink-muted);
  line-height: 1.6;
  .notes-label {
    font-weight: 600;
    color: var(--ink);
  }
}

/* 题目列表 */
.items-section {
  margin-top: 24px;
}

.items-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 12px;
  gap: 12px;

  h3 {
    margin: 0;
    font-size: 15.5px;
    font-weight: 700;
  }
}

.items-head-left {
  display: flex;
  align-items: baseline;
  gap: 10px;
}

.analyzed-hint {
  font-size: 12.5px;
  color: var(--ink-soft);
}

.items-empty {
  padding: 36px 20px;
  text-align: center;
  border: 1px dashed var(--line-strong);
  border-radius: 12px;
  color: var(--ink-muted);
  font-size: 13.5px;

  p {
    margin: 0 0 14px;
  }
}

.items-empty-btns {
  display: flex;
  justify-content: center;
  gap: 10px;
}

.qa-list {
  list-style: none;
  margin: 0;
  padding: 0;
}

.qa-row {
  padding: 20px 0;
  border-top: 1px solid var(--line);

  &:last-child {
    border-bottom: 1px solid var(--line);
  }
}

.qa-row-top {
  display: grid;
  grid-template-columns: 32px minmax(0, 1fr) auto;
  gap: 12px;
  align-items: start;
}

.qa-index {
  font-size: 13px;
  font-weight: 700;
  color: var(--ink-soft);
  padding-top: 3px;
}

.qa-question {
  margin: 0;
  font-size: 15.5px;
  font-weight: 600;
  color: var(--ink);
  line-height: 1.5;
}

.qa-meta-line {
  margin-top: 6px;
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.ts-chip {
  padding: 2px 8px;
  border-radius: 999px;
  border: 1px solid var(--accent-line);
  background: var(--accent-soft);
  color: var(--accent);
  font-size: 11.5px;
  font-weight: 600;
  cursor: pointer;
  &:hover {
    background: var(--accent);
    color: #FCFCFA;
  }
}

.ts-plain,
.qa-time {
  font-size: 11.5px;
  color: var(--ink-soft);
}

.verdict-pill {
  padding: 1px 8px;
  border-radius: 999px;
  font-size: 11.5px;
  font-weight: 600;

  &.v-high {
    background: var(--signal-soft);
    color: var(--signal);
  }
  &.v-mid {
    background: var(--accent-soft);
    color: var(--accent);
  }
  &.v-warn {
    background: rgba(169, 110, 36, 0.12);
    color: #8F5B1B;
  }
  &.v-low {
    background: rgba(180, 65, 60, 0.10);
    color: #B4413C;
  }
}

.qa-score-col {
  display: flex;
  align-items: baseline;
  gap: 2px;
  white-space: nowrap;
}

.qa-score {
  font-size: 20px;
  font-weight: 700;
  font-variant-numeric: tabular-nums;
  &.is-pending {
    color: var(--ink-soft);
  }
}

.qa-score-sub {
  font-size: 12px;
  color: var(--ink-soft);
}

/* 分数语义色 */
.tone-high {
  color: var(--signal);
  .score-num {
    color: var(--signal);
  }
}
.tone-mid {
  color: var(--accent);
  .score-num {
    color: var(--accent);
  }
}
.tone-warn {
  color: #A96E24;
  .score-num {
    color: #A96E24;
  }
}
.tone-low {
  color: #B4413C;
  .score-num {
    color: #B4413C;
  }
}

.qa-answer-block {
  margin: 12px 0 0 44px;
  padding: 10px 14px;
  border-radius: 8px;
  background: var(--bg);
}

.block-label {
  display: block;
  font-size: 11.5px;
  font-weight: 600;
  color: var(--ink-soft);
  margin-bottom: 4px;
}

.qa-answer-text {
  margin: 0;
  font-size: 13.5px;
  color: var(--ink);
  line-height: 1.7;
  white-space: pre-wrap;
}

.qa-answer-empty {
  margin: 0;
  font-size: 13px;
  color: var(--ink-soft);
}

.qa-eval-block {
  margin: 10px 0 0 44px;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.eval-line {
  display: grid;
  grid-template-columns: 44px minmax(0, 1fr);
  gap: 8px;
  align-items: start;
  font-size: 13px;
  line-height: 1.65;

  p {
    margin: 0;
    color: var(--ink);
    white-space: pre-wrap;
  }
}

.eval-tag {
  display: inline-flex;
  justify-content: center;
  padding: 1px 0;
  border-radius: 4px;
  font-size: 11.5px;
  font-weight: 600;
  margin-top: 2px;
}

.eval-line.is-good .eval-tag {
  background: var(--signal-soft);
  color: var(--signal);
}
.eval-line.is-issue .eval-tag {
  background: rgba(180, 65, 60, 0.10);
  color: #B4413C;
}
.eval-line.is-exp .eval-tag {
  background: var(--accent-soft);
  color: var(--accent);
}

.qa-actions {
  margin: 10px 0 0 44px;
  display: flex;
  gap: 14px;
}

.row-action {
  border: none;
  background: transparent;
  padding: 0;
  color: var(--ink-muted);
  font-size: 12.5px;
  cursor: pointer;

  &:hover:not(:disabled) {
    color: var(--accent);
  }
  &.danger:hover:not(:disabled) {
    color: #B4413C;
  }
  &:disabled {
    opacity: 0.6;
    cursor: not-allowed;
  }
}

/* 弹窗表单 */
.dlg-form {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.form-row {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.form-label {
  font-size: 13px;
  font-weight: 600;
  color: var(--ink);
}

.form-grid-2 {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px;
}

.form-grid-3 {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 12px;
}

.file-picker {
  display: flex;
  flex-direction: column;
  gap: 6px;
  padding: 10px 12px;
  border-radius: 8px;
  border: 1px dashed var(--line-strong);
  background: var(--bg);

  &.compact {
    padding: 8px 10px;
  }
}

.picked-meta {
  font-size: 12px;
  color: var(--accent);
}

.label-with-tools {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.tool-chip-group {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.tool-chip {
  padding: 3px 10px;
  border-radius: 999px;
  border: 1px solid var(--accent-line);
  background: var(--surface);
  color: var(--accent);
  font-size: 12px;
  font-weight: 600;
  cursor: pointer;

  &.active {
    background: #B4413C;
    border-color: #B4413C;
    color: #fff;
  }
}

.form-tip {
  margin: 0;
  font-size: 12px;
  color: var(--ink-soft);
  line-height: 1.55;
}

.dlg-qa-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-top: 4px;
}

.dlg-qa-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
  max-height: 300px;
  overflow-y: auto;
  padding-right: 4px;
}

.dlg-qa-card {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 12px;
  border-radius: 10px;
  background: var(--bg);
  border: 1px solid var(--line);
}

.dlg-qa-card-top {
  display: flex;
  justify-content: space-between;
  align-items: center;
  font-size: 12px;
  color: var(--ink-muted);
}

.dlg-ts-wrap {
  display: flex;
  align-items: center;
  gap: 8px;
}

.ts-label {
  font-size: 12px;
  color: var(--ink-soft);
}

.parse-options {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.mono {
  font-family: var(--mono);
}

@media (max-width: 1024px) {
  .bible-workspace {
    grid-template-columns: 1fr;
  }
  .ledger-col {
    position: static;
  }
  .ledger-list {
    max-height: 280px;
  }
}

@media (max-width: 640px) {
  .bible-wrap {
    padding: 0 14px;
  }
  .desk-col {
    padding: 18px 16px 24px;
  }
  .form-grid-2,
  .form-grid-3 {
    grid-template-columns: 1fr;
  }
  .qa-answer-block,
  .qa-eval-block,
  .qa-actions {
    margin-left: 0;
  }
}
</style>
