"""
Unit tests for Analytics API endpoints.

Tests the FastAPI endpoint handlers in the analytics router.

NOTE: The actual endpoint handlers now accept a ``Request`` object as the
first parameter and return ``ApiResponse`` envelope dicts (via
``ApiResponse.create_success(...).model_dump()`` /
``ApiResponse.create_error(...).model_dump()``)
instead of raising ``HTTPException``.  These tests create a lightweight mock
``Request`` and assert on the envelope structure.
"""

import pytest
from unittest.mock import AsyncMock, MagicMock, patch
from fastapi import status

from app.api.v1.analytics import (
    get_user_metrics,
    get_spending_trends,
    get_cash_flow_analysis,
    get_recommendations,
    get_robo_advisory,
    calculate_fraud_score,
    get_transaction_fraud_score,
    get_user_high_risk_transactions,
)
from app.models.schemas import (
    GetAnalyticsRequest,
    GetSpendingTrendsRequest,
    GetRecommendationsResponse,
    GetRoboAdvisoryRequest,
    GetFraudScoreRequest,
    UserMetricsResponse,
    SpendingTrendResponse,
    CashFlowAnalysis,
)


def _make_mock_request(*, with_limiter: bool = False, body: bytes = b""):
    """Create a lightweight ``Request`` suitable for endpoint calls.

    A real starlette Request is required because @limiter.limit (slowapi)
    rejects non-Request instances. The request satisfies the attributes the
    analytics handlers access:
    - ``request.state.request_id``
    - ``request.url.path``
    - ``request.app.state.limiter`` (when *with_limiter* is True)
    - ``request.body()`` (async, for idempotency cache)
    """
    from starlette.requests import Request

    scope = {
        "type": "http",
        "method": "POST",
        "path": "/test",
        "headers": [],
        "client": ("127.0.0.1", 1234),
        "server": ("test", 80),
    }
    async def _receive():
        return {"type": "http.request", "body": body, "more_body": False}

    request = Request(scope, receive=_receive)
    request.state.request_id = "test-request-id"
    if with_limiter:
        app_mock = MagicMock()
        app_mock.state.limiter = MagicMock()
        app_mock.state.limiter.check = MagicMock(return_value=True)
        request.scope["app"] = app_mock
    return request


def _auth_claims(user_id: str) -> dict:
    return {"sub": user_id, "account_id": user_id}


@pytest.fixture
def sample_user_metrics_response():
    """Create sample user metrics response."""
    from app.database import UserMetricsEntity
    from datetime import datetime
    from decimal import Decimal

    return UserMetricsEntity(
        user_id="user_123",
        total_transactions=100,
        total_amount=Decimal("10000000.00"),
        average_transaction=Decimal("100000.00"),
        last_transaction_date=datetime.utcnow(),
        account_age_days=365,
        kyc_status="VERIFIED",
    )


@pytest.fixture
def sample_spending_trends_response():
    """Create sample spending trends response."""
    from app.models.schemas import SpendingPattern
    from decimal import Decimal

    return SpendingTrendResponse(
        period="30 days",
        total_spending=Decimal("8000000.00"),
        spending_by_category=[
            SpendingPattern(
                category="FOOD",
                amount=Decimal("3000000.00"),
                percentage=37.5,
                transaction_count=30,
                trend="stable",
            )
        ],
        month_over_month_change=15.5,
        top_merchants=[
            {
                "merchant_id": "merchant_1",
                "total_amount": 1500000.0,
                "transaction_count": 20,
            }
        ],
    )


@pytest.fixture
def sample_cash_flow_response():
    """Create sample cash flow analysis response."""
    from decimal import Decimal

    return CashFlowAnalysis(
        period="30 days",
        income=Decimal("15000000.00"),
        expenses=Decimal("8000000.00"),
        net_cash_flow=Decimal("7000000.00"),
        income_by_source=[],
        expenses_by_category=[],
    )


@pytest.fixture
def sample_robo_advisory_request():
    """Create sample robo advisory request."""
    from app.models.schemas import RiskAssessmentQuestions, InvestmentTimeHorizon

    return GetRoboAdvisoryRequest(
        user_id="user_123",
        risk_questions=RiskAssessmentQuestions(
            age=30,
            monthly_income=10000000.0,
            monthly_expenses=5000000.0,
            total_savings=50000000.0,
            investment_experience=3,
            risk_tolerance="medium",
            investment_goal="wealth_growth",
            time_horizon=InvestmentTimeHorizon.MEDIUM_TERM,
        ),
        monthly_investment_amount=2000000.0,
    )


@pytest.fixture
def sample_fraud_score_request():
    """Create sample fraud score request."""
    return GetFraudScoreRequest(
        transaction_id="txn_12345",
        user_id="user_67890",
        amount=500000.0,
        currency="IDR",
        transaction_type="TRANSFER",
        metadata={},
    )


class TestAnalyticsAPIEndpoints:
    """Test suite for Analytics API endpoints."""

    @pytest.mark.asyncio
    async def test_get_user_metrics_success(
        self, mock_db_session, sample_user_metrics_response
    ):
        """Test successful user metrics retrieval."""
        mock_request = _make_mock_request()

        with patch("app.api.v1.analytics.AnalyticsService") as mock_service_class:
            mock_service = AsyncMock()
            mock_service.get_user_metrics.return_value = sample_user_metrics_response
            mock_service_class.return_value = mock_service

            result = await get_user_metrics(
                mock_request, "user_123", mock_db_session, _auth_claims("user_123")
            )

            assert isinstance(result, dict)
            assert result["success"] is True
            assert result["data"]["user_id"] == "user_123"
            assert result["data"]["total_transactions"] == 100
            assert result["data"]["kyc_status"] == "VERIFIED"

    @pytest.mark.asyncio
    async def test_get_user_metrics_not_found(self, mock_db_session):
        """Test user metrics retrieval when user not found."""
        mock_request = _make_mock_request()

        with patch("app.api.v1.analytics.AnalyticsService") as mock_service_class:
            mock_service = AsyncMock()
            mock_service.get_user_metrics.return_value = None
            mock_service_class.return_value = mock_service

            result = await get_user_metrics(
                mock_request,
                "nonexistent_user",
                mock_db_session,
                _auth_claims("nonexistent_user"),
            )

            assert isinstance(result, dict)
            assert result["success"] is False
            assert result["error"]["code"] == "ANA_VAL_001"

    @pytest.mark.asyncio
    async def test_get_user_metrics_service_error(self, mock_db_session):
        """Test user metrics retrieval when service raises error."""
        mock_request = _make_mock_request()

        with patch("app.api.v1.analytics.AnalyticsService") as mock_service_class:
            mock_service = AsyncMock()
            mock_service.get_user_metrics.side_effect = Exception("Database error")
            mock_service_class.return_value = mock_service

            result = await get_user_metrics(
                mock_request, "user_123", mock_db_session, _auth_claims("user_123")
            )

            assert isinstance(result, dict)
            assert result["success"] is False
            assert result["error"]["code"] == "ANA_SYS_001"

    @pytest.mark.asyncio
    async def test_get_spending_trends_success(
        self, mock_db_session, sample_spending_trends_response
    ):
        """Test successful spending trends retrieval."""
        mock_request = _make_mock_request()
        request_data = GetSpendingTrendsRequest(
            user_id="user_123", period_days=30, group_by="category"
        )

        with patch("app.api.v1.analytics.AnalyticsService") as mock_service_class:
            mock_service = AsyncMock()
            mock_service.get_spending_trends.return_value = (
                sample_spending_trends_response
            )
            mock_service_class.return_value = mock_service

            result = await get_spending_trends(
                mock_request, request_data, mock_db_session, _auth_claims("user_123")
            )

            assert isinstance(result, dict)
            assert result["success"] is True

    @pytest.mark.asyncio
    async def test_get_spending_trends_service_error(self, mock_db_session):
        """Test spending trends when service raises error."""
        mock_request = _make_mock_request()
        request_data = GetSpendingTrendsRequest(
            user_id="user_123", period_days=30, group_by="category"
        )

        with patch("app.api.v1.analytics.AnalyticsService") as mock_service_class:
            mock_service = AsyncMock()
            mock_service.get_spending_trends.side_effect = Exception("Query error")
            mock_service_class.return_value = mock_service

            result = await get_spending_trends(
                mock_request, request_data, mock_db_session, _auth_claims("user_123")
            )

            assert isinstance(result, dict)
            assert result["success"] is False
            assert result["error"]["code"] == "ANA_SYS_002"

    @pytest.mark.asyncio
    async def test_get_cash_flow_analysis_success(
        self, mock_db_session, sample_cash_flow_response
    ):
        """Test successful cash flow analysis retrieval."""
        mock_request = _make_mock_request()
        request_data = GetAnalyticsRequest(user_id="user_123", period_days=30)

        with patch("app.api.v1.analytics.AnalyticsService") as mock_service_class:
            mock_service = AsyncMock()
            mock_service.get_cash_flow_analysis.return_value = sample_cash_flow_response
            mock_service_class.return_value = mock_service

            result = await get_cash_flow_analysis(
                mock_request, request_data, mock_db_session, _auth_claims("user_123")
            )

            assert isinstance(result, dict)
            assert result["success"] is True

    @pytest.mark.asyncio
    async def test_get_cash_flow_analysis_service_error(self, mock_db_session):
        """Test cash flow analysis when service raises error."""
        mock_request = _make_mock_request()
        request_data = GetAnalyticsRequest(user_id="user_123", period_days=30)

        with patch("app.api.v1.analytics.AnalyticsService") as mock_service_class:
            mock_service = AsyncMock()
            mock_service.get_cash_flow_analysis.side_effect = Exception(
                "Analysis error"
            )
            mock_service_class.return_value = mock_service

            result = await get_cash_flow_analysis(
                mock_request, request_data, mock_db_session, _auth_claims("user_123")
            )

            assert isinstance(result, dict)
            assert result["success"] is False
            assert result["error"]["code"] == "ANA_SYS_003"

    @pytest.mark.asyncio
    async def test_get_recommendations_success(self, mock_db_session):
        """Test successful recommendations retrieval."""
        mock_request = _make_mock_request()
        from app.models.schemas import RecommendationType

        with patch("app.api.v1.analytics.AnalyticsService") as mock_service_class:
            mock_service = AsyncMock()
            mock_service.get_recommendations.return_value = [
                {
                    "recommendation_id": "rec_123",
                    "recommendation_type": RecommendationType.SAVINGS_GOAL,
                    "title": "Save more!",
                    "description": "Start saving for your future",
                    "action_url": "/savings",
                    "priority": 1,
                    "metadata": {},
                }
            ]
            mock_service_class.return_value = mock_service

            result = await get_recommendations(
                mock_request, "user_123", mock_db_session, _auth_claims("user_123")
            )

            assert isinstance(result, dict)
            assert result["success"] is True
            assert result["data"]["user_id"] == "user_123"
            assert len(result["data"]["recommendations"]) > 0

    @pytest.mark.asyncio
    async def test_get_recommendations_service_error(self, mock_db_session):
        """Test recommendations when service raises error."""
        mock_request = _make_mock_request()

        with patch("app.api.v1.analytics.AnalyticsService") as mock_service_class:
            mock_service = AsyncMock()
            mock_service.get_recommendations.side_effect = Exception(
                "Recommendation error"
            )
            mock_service_class.return_value = mock_service

            result = await get_recommendations(
                mock_request, "user_123", mock_db_session, _auth_claims("user_123")
            )

            assert isinstance(result, dict)
            assert result["success"] is False
            assert result["error"]["code"] == "ANA_SYS_004"

    @pytest.mark.asyncio
    async def test_get_robo_advisory_success(self, sample_robo_advisory_request):
        """Test successful robo advisory generation."""
        mock_request = _make_mock_request(body=b'{"risk": "moderate"}')

        with patch("app.api.v1.analytics.RoboAdvisoryEngine") as mock_engine_class:
            mock_engine = MagicMock()
            mock_engine.generate_robo_advisory.return_value = {
                "risk_profile": "moderate",
                "portfolio_allocation": {},
                "recommendations": [],
                "expected_annual_return": 12.5,
            }
            mock_engine_class.return_value = mock_engine

            with patch("app.api.v1.analytics.get_cached_result", new_callable=AsyncMock, return_value=None) as mock_get:
                with patch("app.api.v1.analytics.cache_result", new_callable=AsyncMock) as mock_cache:
                    result = await get_robo_advisory(
                        mock_request,
                        sample_robo_advisory_request,
                        idempotency_key="idem-robo-1",
                        auth=_auth_claims("user_123"),
                    )

            assert isinstance(result, dict)
            assert result["success"] is True
            mock_engine.generate_robo_advisory.assert_called_once()
            assert mock_get.call_args.kwargs["request_body"] == mock_cache.call_args.kwargs["request_body"] == b'{"risk": "moderate"}'

    @pytest.mark.asyncio
    async def test_get_robo_advisory_service_error(self, sample_robo_advisory_request):
        """Test robo advisory when service raises error."""
        mock_request = _make_mock_request()

        with patch("app.api.v1.analytics.RoboAdvisoryEngine") as mock_engine_class:
            mock_engine = MagicMock()
            mock_engine.generate_robo_advisory.side_effect = Exception("Advisory error")
            mock_engine_class.return_value = mock_engine

            with patch("app.api.v1.analytics.get_cached_result", new_callable=AsyncMock, return_value=None):
                result = await get_robo_advisory(
                    mock_request,
                    sample_robo_advisory_request,
                    idempotency_key=None,
                    auth=_auth_claims("user_123"),
                )

            assert isinstance(result, dict)
            assert result["success"] is False
            assert result["error"]["code"] == "ANA_SYS_005"

    @pytest.mark.asyncio
    async def test_calculate_fraud_score_success(self, sample_fraud_score_request):
        """Test successful fraud score calculation."""
        mock_request = _make_mock_request(with_limiter=True, body=b'{"amount": 100}')
        from app.models.schemas import FraudDetectionResult, FraudScore, FraudRiskLevel

        mock_result = FraudDetectionResult(
            fraud_score=FraudScore(
                transaction_id="txn_12345",
                user_id="user_67890",
                risk_score=25,
                risk_level=FraudRiskLevel.LOW,
                risk_factors={},
                is_suspicious=False,
                recommended_action="ALLOW",
            ),
            is_blocked=False,
            requires_review=False,
            rule_triggers=[],
        )

        with patch("app.api.v1.analytics.FraudDetectionEngine") as mock_engine_class:
            mock_engine = AsyncMock()
            mock_engine.calculate_fraud_score.return_value = mock_result
            mock_engine_class.return_value = mock_engine

            with patch("app.api.v1.analytics.get_cached_result", new_callable=AsyncMock, return_value=None) as mock_get:
                with patch("app.api.v1.analytics.cache_result", new_callable=AsyncMock) as mock_cache:
                    result = await calculate_fraud_score(
                        mock_request,
                        sample_fraud_score_request,
                        idempotency_key="idem-fraud-1",
                        auth=_auth_claims("user_67890"),
                    )

            assert isinstance(result, dict)
            assert result["success"] is True
            assert mock_get.call_args.kwargs["request_body"] == mock_cache.call_args.kwargs["request_body"] == b'{"amount": 100}'

    @pytest.mark.asyncio
    async def test_calculate_fraud_score_service_error(
        self, sample_fraud_score_request
    ):
        """Test fraud score calculation when service raises error."""
        mock_request = _make_mock_request(with_limiter=True)

        with patch("app.api.v1.analytics.FraudDetectionEngine") as mock_engine_class:
            mock_engine = AsyncMock()
            mock_engine.calculate_fraud_score.side_effect = Exception(
                "Fraud detection error"
            )
            mock_engine_class.return_value = mock_engine

            with patch("app.api.v1.analytics.get_cached_result", new_callable=AsyncMock, return_value=None):
                result = await calculate_fraud_score(
                    mock_request,
                    sample_fraud_score_request,
                    idempotency_key=None,
                    auth=_auth_claims("user_67890"),
                )

            assert isinstance(result, dict)
            assert result["success"] is False
            assert result["error"]["code"] == "ANA_SYS_006"

    @pytest.mark.asyncio
    async def test_get_transaction_fraud_score_found(
        self, mock_db_session, sample_fraud_score_entity, mock_scalar_result_fn
    ):
        """Test retrieving existing fraud score for transaction."""
        mock_request = _make_mock_request()
        mock_db_session.execute.return_value = mock_scalar_result_fn(
            sample_fraud_score_entity
        )

        result = await get_transaction_fraud_score(
            mock_request,
            "txn_12345",
            mock_db_session,
            _auth_claims("user_67890"),
        )

        assert isinstance(result, dict)
        assert result["success"] is True
        assert result["data"]["fraud_score"]["transaction_id"] == "txn_12345"

    @pytest.mark.asyncio
    async def test_get_transaction_fraud_score_not_found(
        self, mock_db_session, mock_scalar_result_fn
    ):
        """Test retrieving fraud score when transaction not found."""
        mock_request = _make_mock_request()
        mock_db_session.execute.return_value = mock_scalar_result_fn(None)

        result = await get_transaction_fraud_score(
            mock_request,
            "nonexistent_txn",
            mock_db_session,
            _auth_claims("user_123"),
        )

        assert isinstance(result, dict)
        assert result["success"] is False
        assert result["error"]["code"] == "ANA_VAL_002"

    @pytest.mark.asyncio
    async def test_get_transaction_fraud_score_service_error(self, mock_db_session):
        """Test fraud score retrieval when service raises error."""
        mock_request = _make_mock_request()
        mock_db_session.execute.side_effect = Exception("Database error")

        result = await get_transaction_fraud_score(
            mock_request,
            "txn_12345",
            mock_db_session,
            _auth_claims("user_123"),
        )

        assert isinstance(result, dict)
        assert result["success"] is False
        assert result["error"]["code"] == "ANA_SYS_007"

    @pytest.mark.asyncio
    async def test_get_user_high_risk_transactions_success(
        self, mock_db_session, sample_fraud_score_entity, mock_scalars_result_fn
    ):
        """Test retrieving high-risk transactions for user."""
        mock_request = _make_mock_request()
        from datetime import datetime, timedelta
        from app.database import FraudScoreEntity

        mock_entities = [
            FraudScoreEntity(
                score_id=f"score_{i}",
                transaction_id=f"txn_{i}",
                user_id="user_123",
                risk_score=80 + i,
                risk_level="HIGH",
                risk_factors={},
                is_suspicious=True,
                recommended_action="BLOCK",
                is_blocked=True,
                requires_review=True,
                rule_triggers=[],
                scored_at=datetime.utcnow() - timedelta(days=i),
            )
            for i in range(5)
        ]

        mock_db_session.execute.return_value = mock_scalars_result_fn(mock_entities)

        result = await get_user_high_risk_transactions(
            mock_request, "user_123", mock_db_session, _auth_claims("user_123")
        )

        assert isinstance(result, dict)
        assert result["success"] is True
        assert isinstance(result["data"], list)
        assert len(result["data"]) > 0
        assert all("transaction_id" in txn for txn in result["data"])

    @pytest.mark.asyncio
    async def test_get_user_high_risk_transactions_empty(
        self, mock_db_session, mock_scalars_result_fn
    ):
        """Test retrieving high-risk transactions when none exist."""
        mock_request = _make_mock_request()
        mock_db_session.execute.return_value = mock_scalars_result_fn([])

        result = await get_user_high_risk_transactions(
            mock_request, "user_123", mock_db_session, _auth_claims("user_123")
        )

        assert isinstance(result, dict)
        assert result["success"] is True
        assert result["data"] == []

    @pytest.mark.asyncio
    async def test_get_user_high_risk_transactions_service_error(self, mock_db_session):
        """Test high-risk transactions retrieval when service raises error."""
        mock_request = _make_mock_request()
        mock_db_session.execute.side_effect = Exception("Query error")

        result = await get_user_high_risk_transactions(
            mock_request, "user_123", mock_db_session, _auth_claims("user_123")
        )

        assert isinstance(result, dict)
        assert result["success"] is False
        assert result["error"]["code"] == "ANA_SYS_008"


class TestAnalyticsAPIValidation:
    """Test suite for API input validation."""

    @pytest.mark.asyncio
    async def test_get_spending_trends_different_group_by(self, mock_db_session):
        """Test spending trends with different group_by options."""
        mock_request = _make_mock_request()

        with patch("app.api.v1.analytics.AnalyticsService") as mock_service_class:
            mock_service = AsyncMock()
            mock_service.get_spending_trends.return_value = SpendingTrendResponse(
                period="30 days",
                total_spending=0,
                spending_by_category=[],
                month_over_month_change=0,
                top_merchants=[],
            )
            mock_service_class.return_value = mock_service

            for group_by in ["category", "merchant", "day"]:
                request_data = GetSpendingTrendsRequest(
                    user_id="user_123", period_days=30, group_by=group_by
                )
                result = await get_spending_trends(
                    mock_request, request_data, mock_db_session, _auth_claims("user_123")
                )
                assert result is not None
                assert isinstance(result, dict)

    @pytest.mark.asyncio
    async def test_get_spending_trends_custom_period(self, mock_db_session):
        """Test spending trends with custom period."""
        mock_request = _make_mock_request()

        with patch("app.api.v1.analytics.AnalyticsService") as mock_service_class:
            mock_service = AsyncMock()
            mock_service.get_spending_trends.return_value = SpendingTrendResponse(
                period="60 days",
                total_spending=0,
                spending_by_category=[],
                month_over_month_change=0,
                top_merchants=[],
            )
            mock_service_class.return_value = mock_service

            request_data = GetSpendingTrendsRequest(
                user_id="user_123", period_days=60, group_by="category"
            )
            result = await get_spending_trends(
                mock_request, request_data, mock_db_session, _auth_claims("user_123")
            )
            assert result is not None
            assert isinstance(result, dict)

    @pytest.mark.asyncio
    async def test_get_cash_flow_analysis_custom_period(self, mock_db_session):
        """Test cash flow analysis with custom period."""
        mock_request = _make_mock_request()

        with patch("app.api.v1.analytics.AnalyticsService") as mock_service_class:
            mock_service = AsyncMock()
            mock_service.get_cash_flow_analysis.return_value = CashFlowAnalysis(
                period="90 days",
                income=0,
                expenses=0,
                net_cash_flow=0,
                income_by_source=[],
                expenses_by_category=[],
            )
            mock_service_class.return_value = mock_service

            request_data = GetAnalyticsRequest(user_id="user_123", period_days=90)
            result = await get_cash_flow_analysis(
                mock_request, request_data, mock_db_session, _auth_claims("user_123")
            )
            assert result is not None
            assert isinstance(result, dict)

    @pytest.mark.asyncio
    async def test_robo_advisory_various_risk_profiles(self):
        """Test robo advisory with various risk profiles."""
        mock_request = _make_mock_request()
        from app.models.schemas import RiskAssessmentQuestions, InvestmentTimeHorizon

        risk_profiles = [
            RiskAssessmentQuestions(
                age=25, monthly_income=5000000.0, monthly_expenses=3000000.0,
                total_savings=10000000.0, investment_experience=1, risk_tolerance="low",
                investment_goal="retirement", time_horizon=InvestmentTimeHorizon.LONG_TERM
            ),  # Conservative
            RiskAssessmentQuestions(
                age=35, monthly_income=15000000.0, monthly_expenses=8000000.0,
                total_savings=50000000.0, investment_experience=5, risk_tolerance="medium",
                investment_goal="wealth_growth", time_horizon=InvestmentTimeHorizon.MEDIUM_TERM
            ),  # Moderate
            RiskAssessmentQuestions(
                age=45, monthly_income=30000000.0, monthly_expenses=15000000.0,
                total_savings=200000000.0, investment_experience=10, risk_tolerance="high",
                investment_goal="emergency_fund", time_horizon=InvestmentTimeHorizon.SHORT_TERM
            ),  # Aggressive
        ]

        with patch("app.api.v1.analytics.RoboAdvisoryEngine") as mock_engine_class:
            mock_engine = MagicMock()
            mock_engine.generate_robo_advisory.return_value = {
                "risk_profile": "moderate",
                "portfolio_allocation": {},
                "recommendations": [],
                "expected_annual_return": 10.0,
            }
            mock_engine_class.return_value = mock_engine

            with patch("app.api.v1.analytics.get_cached_result", new_callable=AsyncMock, return_value=None):
                with patch("app.api.v1.analytics.cache_result", new_callable=AsyncMock):
                    for risk_questions in risk_profiles:
                        request_data = GetRoboAdvisoryRequest(
                            user_id="user_123",
                            risk_questions=risk_questions,
                            monthly_investment_amount=1000000.0,
                        )
                        result = await get_robo_advisory(
                            mock_request,
                            request_data,
                            idempotency_key=None,
                            auth=_auth_claims("user_123"),
                        )
                        assert result is not None
                        assert isinstance(result, dict)
                        assert result["success"] is True

    @pytest.mark.asyncio
    async def test_fraud_score_different_transaction_types(self):
        """Test fraud score calculation for different transaction types."""
        mock_request = _make_mock_request(with_limiter=True)
        transaction_types = ["TRANSFER", "QRIS", "PAYMENT", "WITHDRAWAL"]

        with patch("app.api.v1.analytics.FraudDetectionEngine") as mock_engine_class:
            from app.models.schemas import FraudDetectionResult, FraudScore, FraudRiskLevel

            mock_result = FraudDetectionResult(
                fraud_score=FraudScore(
                    transaction_id="txn_123",
                    user_id="user_123",
                    risk_score=20,
                    risk_level=FraudRiskLevel.LOW,
                    risk_factors={},
                    is_suspicious=False,
                    recommended_action="ALLOW",
                ),
                is_blocked=False,
                requires_review=False,
                rule_triggers=[],
            )

            mock_engine = AsyncMock()
            mock_engine.calculate_fraud_score.return_value = mock_result
            mock_engine_class.return_value = mock_engine

            with patch("app.api.v1.analytics.get_cached_result", new_callable=AsyncMock, return_value=None):
                with patch("app.api.v1.analytics.cache_result", new_callable=AsyncMock):
                    for txn_type in transaction_types:
                        request_data = GetFraudScoreRequest(
                            transaction_id=f"txn_{txn_type}",
                            user_id="user_123",
                            amount=500000.0,
                            currency="IDR",
                            transaction_type=txn_type,
                            metadata={},
                        )
                        result = await calculate_fraud_score(
                            mock_request,
                            request_data,
                            idempotency_key=None,
                            auth=_auth_claims("user_123"),
                        )
                        assert result is not None
                        assert isinstance(result, dict)
                        assert result["success"] is True
