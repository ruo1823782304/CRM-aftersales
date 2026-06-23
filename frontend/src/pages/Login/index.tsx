import React, { useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { Button, Checkbox, Form, Input, message } from 'antd';
import { LockOutlined, UserOutlined } from '@ant-design/icons';
import { login } from '../../api/auth';
import './login.css';

type LoginFormValues = {
  username: string;
  password: string;
  remember?: boolean;
};

const ButterflyMark: React.FC = () => (
  <svg className="login-butterfly" viewBox="0 0 96 72" aria-hidden="true" focusable="false">
    <defs>
      <linearGradient id="login-butterfly-wing" x1="8" y1="8" x2="88" y2="64" gradientUnits="userSpaceOnUse">
        <stop stopColor="#33d7ff" />
        <stop offset="0.52" stopColor="#0878ff" />
        <stop offset="1" stopColor="#0057d9" />
      </linearGradient>
      <linearGradient id="login-butterfly-body" x1="48" y1="15" x2="48" y2="60" gradientUnits="userSpaceOnUse">
        <stop stopColor="#0a8dff" />
        <stop offset="1" stopColor="#004fc4" />
      </linearGradient>
    </defs>
    <path
      d="M44.5 32.5C35.5 9.5 13.5 5.5 8.7 20.5C4 35.3 19.4 48.6 42.1 39.4C43.4 37.6 44.1 35.2 44.5 32.5Z"
      fill="url(#login-butterfly-wing)"
    />
    <path
      d="M42.6 41.3C25.4 39.9 14.2 48.2 18.6 58.5C23.7 70.4 41.1 62 46 45.2C45.4 43.4 44.2 42.2 42.6 41.3Z"
      fill="url(#login-butterfly-wing)"
      opacity="0.82"
    />
    <path
      d="M51.5 32.5C60.5 9.5 82.5 5.5 87.3 20.5C92 35.3 76.6 48.6 53.9 39.4C52.6 37.6 51.9 35.2 51.5 32.5Z"
      fill="url(#login-butterfly-wing)"
    />
    <path
      d="M53.4 41.3C70.6 39.9 81.8 48.2 77.4 58.5C72.3 70.4 54.9 62 50 45.2C50.6 43.4 51.8 42.2 53.4 41.3Z"
      fill="url(#login-butterfly-wing)"
      opacity="0.82"
    />
    <path
      d="M48 18.5C51.1 23.2 52.4 29.9 51.5 38.7C50.8 45.8 49.8 52.1 48 58.5C46.2 52.1 45.2 45.8 44.5 38.7C43.6 29.9 44.9 23.2 48 18.5Z"
      fill="url(#login-butterfly-body)"
    />
    <path
      d="M38 15.5C42 16 45.1 18 48 22.2C50.9 18 54 16 58 15.5"
      fill="none"
      stroke="#006dff"
      strokeLinecap="round"
      strokeWidth="3"
    />
    <path d="M25 20.5C31.6 22 36.2 25.8 39.8 31.8" fill="none" stroke="#ffffff" strokeLinecap="round" strokeWidth="3" opacity="0.46" />
    <path d="M71 20.5C64.4 22 59.8 25.8 56.2 31.8" fill="none" stroke="#ffffff" strokeLinecap="round" strokeWidth="3" opacity="0.46" />
  </svg>
);

const Login: React.FC = () => {
  const navigate = useNavigate();
  const [loading, setLoading] = useState(false);

  const onFinish = async (values: LoginFormValues) => {
    setLoading(true);
    try {
      const res = await login({ username: values.username, password: values.password });
      localStorage.setItem('token', res.token);
      // 清除到期弹窗会话标记：每次登录重新弹一次
      sessionStorage.removeItem('dispatchAlertShown');
      message.success('登录成功');
      navigate('/dashboard');
    } catch {
      // 错误已由 request.ts 拦截器处理
    } finally {
      setLoading(false);
    }
  };

  return (
    <main className="login-page">
      <div className="login-background-brand" aria-hidden="true">
        <ButterflyMark />
        <div className="login-background-brand-copy">
          <strong>客服看板系统</strong>
          <span>Customer Service Dashboard System</span>
        </div>
      </div>

      <div className="login-shell">
        <section className="login-panel" aria-labelledby="login-title">
          <div className="login-brand">
            <div className="login-logo-frame">
              <img src="/logo.png" alt="客服看板系统" className="login-logo" />
            </div>
            <h1 id="login-title">客服看板系统</h1>
            <p>Customer Service Dashboard System</p>
            <div className="login-title-rule" aria-hidden="true">
              <span />
            </div>
          </div>

          <Form<LoginFormValues>
            className="login-form"
            onFinish={onFinish}
            size="large"
            autoComplete="off"
            initialValues={{ username: 'admin', remember: true }}
          >
            <Form.Item name="username" rules={[{ required: true, message: '请输入登录名' }]}>
              <Input
                prefix={<UserOutlined className="login-input-icon" />}
                placeholder="登录名"
                autoComplete="username"
              />
            </Form.Item>

            <Form.Item name="password" rules={[{ required: true, message: '请输入密码' }]}>
              <Input.Password
                prefix={<LockOutlined className="login-input-icon" />}
                placeholder="密码"
                autoComplete="current-password"
              />
            </Form.Item>

            <div className="login-form-tools">
              <Form.Item name="remember" valuePropName="checked" noStyle>
                <Checkbox>记住我</Checkbox>
              </Form.Item>
              <button type="button" className="login-text-button">
                忘记密码?
              </button>
            </div>

            <Form.Item className="login-submit-item">
              <Button type="primary" htmlType="submit" block loading={loading} className="login-submit">
                登录
              </Button>
            </Form.Item>
          </Form>

          <footer className="login-footer">© 2026 客服看板系统 版权所有</footer>
        </section>
      </div>
    </main>
  );
};

export default Login;
