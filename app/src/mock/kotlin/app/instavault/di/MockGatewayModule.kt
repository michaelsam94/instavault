package app.instavault.di

import app.instavault.domain.port.OtpGateway
import app.instavault.domain.port.SettlementGateway
import app.instavault.network.FakeSettlementEngine
import app.instavault.network.MockOtpGateway
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
abstract class MockGatewayModule {
    @Binds abstract fun settlement(impl: FakeSettlementEngine): SettlementGateway

    @Binds abstract fun otp(impl: MockOtpGateway): OtpGateway
}
