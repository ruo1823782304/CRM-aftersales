import React, { useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { Form, Input, Button, Card, Typography, message } from 'antd';
import { UserOutlined, LockOutlined, SafetyCertificateOutlined } from '@ant-design/icons';
import { login } from '../../api/auth';

const { Title, Text } = Typography;

const Login: React.FC = () => {
  const navigate = useNavigate();
  const [loading, setLoading] = useState(false);

  const onFinish = async (values: { username: string; password: string }) => {
    setLoading(true);
    try {
      const res = await login({ username: values.username, password: values.password });
      localStorage.setItem('token', res.token);
      message.success('登录成功');
      navigate('/dashboard');
    } catch {
      // 错误已由 request.ts 拦截器处理
    } finally {
      setLoading(false);
    }
  };

  return (
    <div
      style={{
        minHeight: '100vh',
        display: 'flex',
        justifyContent: 'center',
        alignItems: 'center',
        background: 'linear-gradient(135deg, #001529 0%, #1890FF 100%)',
        position: 'relative',
        overflow: 'hidden',
      }}
    >
      <div
        style={{
          position: 'absolute',
          width: 600,
          height: 600,
          borderRadius: '50%',
          background: 'rgba(255,255,255,0.03)',
          top: -200,
          right: -100,
        }}
      />
      <div
        style={{
          position: 'absolute',
          width: 400,
          height: 400,
          borderRadius: '50%',
          background: 'rgba(255,255,255,0.03)',
          bottom: -150,
          left: -80,
        }}
      />

      <Card
        style={{
          width: 420,
          borderRadius: 12,
          boxShadow: '0 12px 40px rgba(0, 0, 0, 0.2)',
          border: 'none',
          position: 'relative',
          zIndex: 1,
        }}
        styles={{ body: { padding: '48px 36px 36px' } }}
      >
        <div style={{ textAlign: 'center', marginBottom: 36 }}>
          <div
            style={{
              width: 64,
              height: 64,
              borderRadius: 16,
              background: 'linear-gradient(135deg, #1890FF 0%, #096DD9 100%)',
              display: 'inline-flex',
              alignItems: 'center',
              justifyContent: 'center',
              marginBottom: 16,
              boxShadow: '0 4px 12px rgba(24, 144, 255, 0.4)',
            }}
          >
            <SafetyCertificateOutlined style={{ fontSize: 32, color: '#fff' }} />
          </div>
          <Title level={3} style={{ marginBottom: 4, color: '#001529', fontWeight: 600 }}>
            企业售后服务管理系统
          </Title>
          <Text type="secondary" style={{ fontSize: 13 }}>
            Enterprise After-sales Service Management
          </Text>
        </div>

        <Form onFinish={onFinish} size="large" autoComplete="off">
          <Form.Item name="username" rules={[{ required: true, message: '请输入登录名' }]}>
            <Input
              prefix={<UserOutlined style={{ color: '#bfbfbf' }} />}
              placeholder="登录名"
              style={{ height: 46, borderRadius: 8 }}
            />
          </Form.Item>
          <Form.Item name="password" rules={[{ required: true, message: '请输入密码' }]}>
            <Input.Password
              prefix={<LockOutlined style={{ color: '#bfbfbf' }} />}
              placeholder="密码"
              style={{ height: 46, borderRadius: 8 }}
            />
          </Form.Item>
          <Form.Item style={{ marginBottom: 12 }}>
            <Button
              type="primary"
              htmlType="submit"
              block
              loading={loading}
              style={{
                height: 46,
                fontSize: 16,
                borderRadius: 8,
                fontWeight: 500,
                background: 'linear-gradient(135deg, #1890FF 0%, #096DD9 100%)',
                boxShadow: '0 4px 12px rgba(24, 144, 255, 0.35)',
              }}
            >
              登 录
            </Button>
          </Form.Item>
        </Form>

        <div style={{ textAlign: 'center', marginTop: 8 }}>
          <Text type="secondary" style={{ fontSize: 12 }}>
            © 2026 企业售后服务管理系统
          </Text>
        </div>
      </Card>
    </div>
  );
};

export default Login;
