import router from '@/router/index.js'
import { useSocketStore } from '@/stores/socket.js'
import http from '@/utils/http.js'
import dayjs from 'dayjs'
import Cookie from 'js-cookie'
import { defineStore } from 'pinia'
import { reactive } from 'vue'

export const useUserStore = defineStore('user', () => {

    const user = reactive({
        avatar: null,
        email: null,
        visitor: true,
        nickname: null,
        username: null,
        rating: 0
    })

    const waitGame = reactive({
        status: false,
        code: '',
        boardSize: 0,
        type: 'SHORT',
        mode: 'CASUAL',
        duration: 0,
        stepDuration: 0,
        timestamp: 0
    })

    const socketStore = useSocketStore()

    const refreshInfo = () => {
        const userIsVisitor = Cookie.get('userIsVisitor')
        user.visitor = userIsVisitor !== 'false'
        if (!user.visitor) {
            http.post('/user/info').then(res => {
                Object.assign(user, res)
                setIsVisitorCookie(false)
                socketStore.reconnect()
            })
        } else {
            socketStore.reconnect()
        }
    }

    const login = () => {
        user.visitor = false
        setIsVisitorCookie(false)
        refreshInfo()
        router.push('/')
    }

    const logout = () => {
        setIsVisitorCookie(true)
        user.visitor = true
        http.post('/auth/signout').then(() => {
            refreshInfo()
            if (router.currentRoute.value.path !== '/') {
                router.push('/')
            }
        })
    }

    const setIsVisitorCookie = value => {
        Cookie.set('userIsVisitor', value, { expires: 999 })
    }

    const startWaitGame = (info) => {
        Object.assign(waitGame, {
            ...info,
            code: info.mode === 'CASUAL' ? info.code : '',
            status: true,
            timestamp: dayjs().unix()
        })
    }

    const closeWaitGame = () => {
        Object.assign(waitGame, {
            code: '',
            status: false,
            boardSize: 0,
            type: 'SHORT',
            mode: 'CASUAL',
            duration: 0,
            stepDuration: 0,
            timestamp: 0
        })
    }

    return { user, waitGame, refreshInfo, login, logout, startWaitGame, closeWaitGame }
})
