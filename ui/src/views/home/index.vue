<script setup>
import Icon from '@/components/icon/Icon.vue'
import { TypeConstant } from '@/utils/constant.js'
import router from '@/router/index.js'
import { useUserStore } from '@/stores/user.js'
import http from '@/utils/http'
import { throttle } from '@/utils/index.js'
import { computed, reactive, ref, watch } from 'vue'
import Go from '@/components/go/Go.vue'

const { user, waitGame } = useUserStore()

// 段位/级位等级（根据积分划分）
const RANKS = [
    { min: 2200, name: '九段' },
    { min: 2000, name: '八段' },
    { min: 1800, name: '七段' },
    { min: 1600, name: '六段' },
    { min: 1500, name: '五段' },
    { min: 1400, name: '四段' },
    { min: 1300, name: '三段' },
    { min: 1200, name: '二段' },
    { min: 1100, name: '一段' },
    { min: 1000, name: '一级' },
    { min: 800, name: '二级' },
    { min: 600, name: '三级' },
    { min: 400, name: '四级' },
    { min: 200, name: '五级' },
    { min: 0, name: '新手' }
]

const level = computed(() => RANKS.find(item => user.rating >= item.min)?.name || '新手')

// 等级配色：段位金色、级位蓝色、新手灰色
const levelTier = computed(() => {
    const name = level.value
    if (name.endsWith('段')) return 'gold'
    if (name.endsWith('级')) return 'blue'
    return 'grey'
})

// 战队等级配色
const TEAM_LEVEL_COLORS = {
    '钻石': '#5fd0f5',
    '黄金': '#F0B01A',
    '白银': '#aeb4c2',
    '青铜': '#c98a5b'
}

const teamLevelColor = computed(() => TEAM_LEVEL_COLORS[team.level] || '#F0B01A')

// 成员头像底色（按昵称稳定取色）
const AVATAR_COLORS = ['#3E7DD6', '#26A69A', '#F0A03A', '#9C6ADE', '#E0607E', '#43A047']
const avatarColor = nickname => {
    let hash = 0
    for (let i = 0; i < nickname.length; i++) {
        hash = (hash * 31 + nickname.charCodeAt(i)) >>> 0
    }
    return AVATAR_COLORS[hash % AVATAR_COLORS.length]
}

// 每日一题（示例死活题：黑先）
const dailyPuzzle = reactive({
    size: 9,
    difficulty: '入门',
    blackFirst: true,
    points: [
        { type: 'white', x: 0, y: 1 },
        { type: 'white', x: 1, y: 0 },
        { type: 'white', x: 1, y: 1 },
        { type: 'black', x: 0, y: 2 },
        { type: 'black', x: 1, y: 2 },
        { type: 'black', x: 2, y: 0 },
        { type: 'black', x: 2, y: 1 },
        { type: 'black', x: 2, y: 2 }
    ]
})

// 战队信息（示例数据，后续可接入战队接口）
const team = reactive({
    name: '弈秋战队',
    slogan: '以棋会友，以弈修心',
    score: 56240,
    level: '黄金',
    members: 42,
    memberLimit: 60,
    rank: 3,
    membersList: [
        { nickname: '弈秋', rating: 2050, role: '队长' },
        { nickname: '烂柯', rating: 1880, role: '副队长' },
        { nickname: '坐隐', rating: 1750, role: '成员' },
        { nickname: '忘忧', rating: 1620, role: '成员' }
    ]
})
const games = reactive({
    page: 1,
    total: 0,
    list: []
})
const tableLoading = ref(false)

const searchHandle = throttle(() => {
    if (tableLoading.value) {
        return
    }
    tableLoading.value = true
    Object.assign(games, {
        page: 1,
        total: 0,
        list: []
    })
    http.get('/game/search', { page: games.page }).then(res => {
        Object.assign(games, res)
        tableLoading.value = false
    }).catch(() => {
        tableLoading.value = false
    })
})

searchHandle()

const tableRowClickHandle = throttle(game => {
    if (game.username === user.username) {
        return
    }
    http.post('/game/join/' + game.code).then(() => {
        router.push('/' + game.code)
    })
})

watch(waitGame, searchHandle)

const ongoingRooms = ref([])

http.get('/room/ongoing').then(res => {
    ongoingRooms.value = res
}).catch(() => {
    ongoingRooms.value = []
})
const tab = ref(1)
</script>

<template>
  <div class="lobby-wrap container">
    <div class="lobby-side">
      <div class="panel team-panel">
        <div class="panel-header">
          <span class="panel-title">我的战队</span>
          <Icon name="star" size="1rem" color="#F0B01A"/>
        </div>
        <div class="team-badge">
          <div class="team-emblem" :style="{ borderColor: teamLevelColor }">
            <Icon name="star" size="1.5rem" color="#fff"/>
          </div>
          <div class="team-meta">
            <div class="team-name">{{ team.name }}</div>
            <div class="team-slogan">{{ team.slogan }}</div>
          </div>
          <div class="team-side">
            <div class="team-members">
              <span>{{ team.members }}/{{ team.memberLimit }}</span>
            </div>
            <span class="team-level" :style="{ color: teamLevelColor, borderColor: teamLevelColor }">{{ team.level }}</span>
          </div>
        </div>
        <div class="member-list">
          <div class="member-item" v-for="member in team.membersList" :key="member.nickname">
            <div class="member-avatar" :style="{ background: avatarColor(member.nickname) }">{{ member.nickname.charAt(0) }}</div>
            <div class="member-info">
              <div class="member-name">{{ member.nickname }}</div>
              <div class="member-rating">{{ member.rating }} 分</div>
            </div>
            <span class="member-role" :class="member.role === '队长' ? 'is-leader' : ''">{{ member.role }}</span>
          </div>
        </div>
      </div>
    </div>
    <div class="lobby-table">
      <v-tabs
          v-model="tab"
          align-tabs="center"
          color="orange-darken-4"
          grow
      >
        <v-tab fixed :value="1">快速开始</v-tab>
        <v-tab fixed :value="2">游戏大厅</v-tab>
        <v-tab fixed :value="3">正在进行</v-tab>
      </v-tabs>
      <v-tabs-window v-model="tab">
        <v-tabs-window-item :value="3">
          <v-container fluid>
            <v-row>
              <v-col v-for="item in ongoingRooms" :key="item.info.code" cols="12" md="4" class="text-center">
                <RouterLink :to="`/${item.info.code}`" class="text-body-small text-black" @click.stop>
                  <div class="d-flex justify-space-between" style="margin-bottom: 2px">
                    <span>{{ item.black.nickname }} <img width="10px" src="@/assets/img/w.png" alt="白棋"/></span>
                    <span>vs</span>
                    <span><img width="10px" src="@/assets/img/b.png" alt="黑棋"/> {{ item.white.nickname }}</span>
                  </div>
                  <v-responsive :aspect-ratio="1" style="pointer-events: none;">
                    <Go :points="item.steps" :size="item.info.boardSize" :label="false"/>
                  </v-responsive>
                  <div class="d-flex justify-space-between">
                    <span>1目•57s</span>
                    <span>12s•12目</span>
                  </div>
                </RouterLink>
              </v-col>
            </v-row>
          </v-container>
        </v-tabs-window-item>
        <v-tabs-window-item
            v-for="n in 2"
            :key="n"
            :value="n"
        >
          <v-container fluid>
            <div class="toggle-filter">
              <div class="search-wrap">
                <div class="btn-icon">
                  <Icon name="search" size="14px"/>
                </div>
                <input class="search-input" type="text" placeholder="搜索房棋手名称或房间编号"/>
              </div>
              <div class="btn-group">
                <div class="btn-icon" @click="searchHandle">
                  <Icon name="refresh" size="18px"/>
                </div>
                <div class="btn-icon">
                  <Icon name="settings" size="18px"/>
                </div>
              </div>
            </div>
            <table class="table">
              <thead>
              <tr>
                <td>棋手</td>
                <td>尺寸</td>
                <td>时间</td>
                <td>积分</td>
                <td>模式</td>
              </tr>
              </thead>
              <tbody>
              <tr v-for="item in games.list" @click="tableRowClickHandle(item)"
                  :class="item.username === user.username ? 'own-row' : ''"
                  :title="item.username === user.username ? '自己的对局' : '加入对局'">
                <td>{{ item.nickname }}</td>
                <td>{{ item.boardSize }}x{{ item.boardSize }}</td>
                <td>10h+6s</td>
                <td>{{ item.score }}</td>
                <td>{{ TypeConstant.find(type => item.type === type.value).label }}</td>
              </tr>
              </tbody>
            </table>
          </v-container>
        </v-tabs-window-item>
      </v-tabs-window>
    </div>
    <div class="lobby-play">
      <div class="panel">
        <div class="user-panel">
          <div class="user-head">
            <img class="user-avatar" :src="user.avatar ? '/api/static/avatar/' + user.avatar : '/avatar-error.jpg'" alt="头像"/>
            <div class="user-meta">
              <div class="user-nickname">{{ user.nickname || '游客' }}</div>
              <div class="user-username">@{{ user.username || '未登录' }}</div>
            </div>
            <span class="level-badge" :class="`tier-${ levelTier }`">{{ level }}</span>
          </div>
          <div class="user-stats">
            <div class="metric">
              <div class="metric-value">{{ user.rating }}</div>
              <div class="metric-label">积分</div>
            </div>
            <div class="metric">
              <div class="metric-value" :class="`text-${ levelTier }`">{{ level }}</div>
              <div class="metric-label">等级</div>
            </div>
          </div>
        </div>

        <div class="daily-panel mt-4">
          <div class="panel-header">
            <span class="panel-title">每日一题</span>
            <span class="daily-tag">{{ dailyPuzzle.difficulty }}</span>
          </div>
          <div class="daily-board">
            <Go :size="dailyPuzzle.size" :points="dailyPuzzle.points" :label="false"/>
          </div>
          <div class="daily-footer">
            <span class="daily-turn">{{ dailyPuzzle.blackFirst ? '黑先' : '白先' }}</span>
            <span class="daily-desc">角部死活 · 如何做活？</span>
            <span class="daily-action">去挑战</span>
          </div>
        </div>
      </div>
    </div>
  </div>

</template>
<style lang="scss" scoped>
@use './index' as *;
</style>
